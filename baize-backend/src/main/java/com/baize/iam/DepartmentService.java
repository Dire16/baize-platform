package com.baize.iam;

import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 树形部门与场站组织架构服务（sys_department）。
 * 统一承载 集团 -> 二级单位 -> 场站/部门 -> 班组 层级，并与行级 ABAC depot_id 隔离完全对齐。
 */
@Service
@RequiredArgsConstructor
public class DepartmentService {

    private static final Set<String> VALID_TYPES = Set.of("GROUP", "COMPANY", "DEPOT", "TEAM");

    private final JdbcTemplate jdbcTemplate;
    private final AuditLogService auditLogService;

    public Map<String, Object> listDepartmentsWithTree(boolean activeOnly) {
        String sql = """
                SELECT d.id, d.dept_code, d.dept_name, d.parent_code, d.dept_type,
                       d.ancestors, d.leader_name, d.sort_order, d.status, d.description,
                       d.created_at, d.updated_at,
                       (SELECT COUNT(*) FROM sys_user_org u WHERE COALESCE(u.dept_code, u.depot_id) = d.dept_code) AS direct_user_count,
                       (SELECT COUNT(*) FROM sys_department c WHERE c.parent_code = d.dept_code) AS child_count
                FROM sys_department d
                """ + (activeOnly ? " WHERE d.status = 'ACTIVE' " : "") + """
                ORDER BY d.sort_order ASC, d.id ASC
                """;

        List<Map<String, Object>> flat = jdbcTemplate.query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", rs.getLong("id"));
            row.put("deptCode", rs.getString("dept_code"));
            row.put("deptName", rs.getString("dept_name"));
            row.put("parentCode", rs.getString("parent_code"));
            row.put("deptType", rs.getString("dept_type"));
            row.put("ancestors", rs.getString("ancestors") != null ? rs.getString("ancestors") : "");
            row.put("leaderName", rs.getString("leader_name") != null ? rs.getString("leader_name") : "");
            row.put("sortOrder", rs.getInt("sort_order"));
            row.put("status", rs.getString("status"));
            row.put("description", rs.getString("description") != null ? rs.getString("description") : "");
            row.put("directUserCount", rs.getLong("direct_user_count"));
            row.put("childCount", rs.getLong("child_count"));
            return row;
        });

        Map<String, String> labelMap = new LinkedHashMap<>();
        labelMap.put("ALL", "全集团跨场站");
        for (Map<String, Object> row : flat) {
            labelMap.put(String.valueOf(row.get("deptCode")), String.valueOf(row.get("deptName")));
        }

        List<Map<String, Object>> tree = buildTree(flat);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("flat", flat);
        result.put("tree", tree);
        result.put("labelMap", labelMap);
        return result;
    }

    @Transactional
    public Map<String, Object> createDepartment(Map<String, Object> payload, UserContext ctx) {
        String deptCode = requireCode(payload.get("deptCode"), "部门编码 deptCode 不能为空");
        String deptName = requireStr(payload.get("deptName"), "部门名称 deptName 不能为空");
        String parentCode = trimToNull(payload.get("parentCode"));
        String deptType = normalizeType(payload.get("deptType"));
        String leaderName = strOr(payload.get("leaderName"), "");
        int sortOrder = intOr(payload.get("sortOrder"), 50);
        String status = normalizeStatus(payload.get("status"));
        String description = strOr(payload.get("description"), "");

        Long exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_department WHERE dept_code = ?",
                Long.class,
                deptCode
        );
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "部门编码 [" + deptCode + "] 已存在，请使用其他编码");
        }

        String ancestors = computeAncestors(parentCode);

        jdbcTemplate.update(
                """
                INSERT INTO sys_department (
                    dept_code, dept_name, parent_code, dept_type, ancestors,
                    leader_name, sort_order, status, description
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                deptCode, deptName, parentCode, deptType, ancestors,
                leaderName, sortOrder, status, description
        );

        auditLogService.recordAllowed(
                ctx,
                "IAM_DEPT_CHANGE",
                "DEPT:" + deptCode,
                String.format("%s 新建部门 [%s - %s]（上级：%s）", ctx.getDisplayName(), deptCode, deptName, parentCode != null ? parentCode : "根节点"),
                List.of(),
                Map.of("action", "CREATE", "deptCode", deptCode, "deptName", deptName, "parentCode", parentCode != null ? parentCode : "")
        );

        return findByCode(deptCode);
    }

    @Transactional
    public Map<String, Object> updateDepartment(String deptCode, Map<String, Object> payload, UserContext ctx) {
        Map<String, Object> existing = findByCode(deptCode);
        String deptName = requireStr(payload.get("deptName"), "部门名称 deptName 不能为空");
        String newParentCode = payload.containsKey("parentCode")
                ? trimToNull(payload.get("parentCode"))
                : trimToNull(existing.get("parentCode"));
        String deptType = payload.containsKey("deptType")
                ? normalizeType(payload.get("deptType"))
                : String.valueOf(existing.get("deptType"));
        String leaderName = payload.containsKey("leaderName")
                ? strOr(payload.get("leaderName"), "")
                : strOr(existing.get("leaderName"), "");
        int sortOrder = payload.containsKey("sortOrder")
                ? intOr(payload.get("sortOrder"), 50)
                : intOr(existing.get("sortOrder"), 50);
        String status = payload.containsKey("status")
                ? normalizeStatus(payload.get("status"))
                : String.valueOf(existing.get("status"));
        String description = payload.containsKey("description")
                ? strOr(payload.get("description"), "")
                : strOr(existing.get("description"), "");

        if (deptCode.equals(newParentCode)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上级部门不能设置为自身");
        }
        String newAncestors = computeAncestors(newParentCode);
        if (containsCode(newAncestors, deptCode)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上级部门不能选择当前部门的下级节点（避免组织树循环）");
        }

        String oldAncestors = String.valueOf(existing.get("ancestors"));

        jdbcTemplate.update(
                """
                UPDATE sys_department
                SET dept_name = ?, parent_code = ?, dept_type = ?, ancestors = ?,
                    leader_name = ?, sort_order = ?, status = ?, description = ?, updated_at = NOW()
                WHERE dept_code = ?
                """,
                deptName, newParentCode, deptType, newAncestors,
                leaderName, sortOrder, status, description, deptCode
        );

        // 若祖先路径发生变化，级联刷新所有子孙节点的 ancestors
        if (!Objects.equals(oldAncestors, newAncestors)) {
            refreshDescendantAncestors(deptCode, newAncestors);
        }

        // 同步刷新直属该部门用户的 depot_name
        jdbcTemplate.update(
                "UPDATE sys_user_org SET depot_name = ?, updated_at = NOW() WHERE COALESCE(dept_code, depot_id) = ?",
                deptName, deptCode
        );

        auditLogService.recordAllowed(
                ctx,
                "IAM_DEPT_CHANGE",
                "DEPT:" + deptCode,
                String.format("%s 更新部门 [%s - %s]（状态：%s）", ctx.getDisplayName(), deptCode, deptName, status),
                List.of(),
                Map.of("action", "UPDATE", "deptCode", deptCode, "deptName", deptName, "status", status)
        );

        return findByCode(deptCode);
    }

    @Transactional
    public void deleteDepartment(String deptCode, UserContext ctx) {
        Map<String, Object> existing = findByCode(deptCode);

        Long childCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_department WHERE parent_code = ?",
                Long.class,
                deptCode
        );
        if (childCount != null && childCount > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该部门下仍有 " + childCount + " 个子部门，请先移除或迁移子部门");
        }

        Long userCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user_org WHERE COALESCE(dept_code, depot_id) = ?",
                Long.class,
                deptCode
        );
        if (userCount != null && userCount > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该部门下仍有 " + userCount + " 名员工账号，请先调整员工所属部门");
        }

        Long instCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM onto_object_instance WHERE depot_id = ?",
                Long.class,
                deptCode
        );
        if (instCount != null && instCount > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该部门/场站已关联 " + instCount + " 条业务本体台账数据，建议停用而非删除");
        }

        jdbcTemplate.update("DELETE FROM sys_department WHERE dept_code = ?", deptCode);

        auditLogService.recordAllowed(
                ctx,
                "IAM_DEPT_CHANGE",
                "DEPT:" + deptCode,
                String.format("%s 删除部门 [%s - %s]", ctx.getDisplayName(), deptCode, existing.get("deptName")),
                List.of(),
                Map.of("action", "DELETE", "deptCode", deptCode)
        );
    }

    /**
     * 获取指定部门及其全部下级子孙部门编码集合（用于用户列表按部门树筛选）。
     */
    public List<String> getSubtreeDeptCodes(String rootDeptCode) {
        if (rootDeptCode == null || rootDeptCode.isBlank()) {
            return List.of();
        }
        List<Map<String, Object>> all = jdbcTemplate.queryForList(
                "SELECT dept_code, ancestors FROM sys_department"
        );
        List<String> codes = new ArrayList<>();
        codes.add(rootDeptCode);
        for (Map<String, Object> row : all) {
            String code = String.valueOf(row.get("dept_code"));
            String anc = row.get("ancestors") != null ? String.valueOf(row.get("ancestors")) : "";
            if (!code.equals(rootDeptCode) && containsCode(anc, rootDeptCode)) {
                codes.add(code);
            }
        }
        return codes;
    }

    /**
     * 根据部门编码解析完整的 集团名称 / 二级单位名称 / 场站部门名称，供创建和编辑用户自动回填。
     */
    public OrgHierarchy resolveOrgHierarchy(String deptCode) {
        Map<String, Object> target = findByCode(deptCode);
        String deptName = String.valueOf(target.get("deptName"));
        String deptType = String.valueOf(target.get("deptType"));
        String ancestors = String.valueOf(target.get("ancestors"));

        List<String> chainCodes = new ArrayList<>();
        if (!ancestors.isBlank()) {
            for (String p : ancestors.split(",")) {
                if (!p.isBlank()) {
                    chainCodes.add(p.trim());
                }
            }
        }
        chainCodes.add(deptCode);

        Map<String, Map<String, Object>> byCode = new HashMap<>();
        List<Map<String, Object>> all = jdbcTemplate.queryForList(
                "SELECT dept_code, dept_name, dept_type FROM sys_department"
        );
        for (Map<String, Object> r : all) {
            byCode.put(String.valueOf(r.get("dept_code")), r);
        }

        String groupName = "市交通与公用事业国有集团";
        String companyName = deptName;
        for (String c : chainCodes) {
            Map<String, Object> node = byCode.get(c);
            if (node == null) {
                continue;
            }
            String type = String.valueOf(node.get("dept_type"));
            String name = String.valueOf(node.get("dept_name"));
            if ("GROUP".equals(type)) {
                groupName = name;
            } else if ("COMPANY".equals(type)) {
                companyName = name;
            }
        }
        if ("GROUP".equals(deptType)) {
            groupName = deptName;
            companyName = deptName;
        }
        return new OrgHierarchy(deptCode, deptName, groupName, companyName);
    }

    public Map<String, Object> findByCode(String deptCode) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                """
                SELECT id, dept_code, dept_name, parent_code, dept_type,
                       ancestors, leader_name, sort_order, status, description
                FROM sys_department
                WHERE dept_code = ?
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("deptCode", rs.getString("dept_code"));
                    row.put("deptName", rs.getString("dept_name"));
                    row.put("parentCode", rs.getString("parent_code"));
                    row.put("deptType", rs.getString("dept_type"));
                    row.put("ancestors", rs.getString("ancestors") != null ? rs.getString("ancestors") : "");
                    row.put("leaderName", rs.getString("leader_name") != null ? rs.getString("leader_name") : "");
                    row.put("sortOrder", rs.getInt("sort_order"));
                    row.put("status", rs.getString("status"));
                    row.put("description", rs.getString("description") != null ? rs.getString("description") : "");
                    return row;
                },
                deptCode
        );
        if (list.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到部门节点: " + deptCode);
        }
        return list.get(0);
    }

    private String computeAncestors(String parentCode) {
        if (parentCode == null || parentCode.isBlank()) {
            return "";
        }
        Map<String, Object> parent = findByCode(parentCode);
        String parentAnc = String.valueOf(parent.get("ancestors"));
        return parentAnc.isBlank() ? parentCode : parentAnc + "," + parentCode;
    }

    private void refreshDescendantAncestors(String parentCode, String parentAncestors) {
        String childAncestors = parentAncestors.isBlank() ? parentCode : parentAncestors + "," + parentCode;
        List<String> children = jdbcTemplate.queryForList(
                "SELECT dept_code FROM sys_department WHERE parent_code = ?",
                String.class,
                parentCode
        );
        for (String childCode : children) {
            jdbcTemplate.update(
                    "UPDATE sys_department SET ancestors = ?, updated_at = NOW() WHERE dept_code = ?",
                    childAncestors, childCode
            );
            refreshDescendantAncestors(childCode, childAncestors);
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> buildTree(List<Map<String, Object>> flat) {
        Map<String, Map<String, Object>> nodeMap = new LinkedHashMap<>();
        for (Map<String, Object> row : flat) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            copy.put("children", new ArrayList<Map<String, Object>>());
            nodeMap.put(String.valueOf(copy.get("deptCode")), copy);
        }
        List<Map<String, Object>> roots = new ArrayList<>();
        for (Map<String, Object> node : nodeMap.values()) {
            String parentCode = node.get("parentCode") != null ? String.valueOf(node.get("parentCode")) : null;
            if (parentCode != null && nodeMap.containsKey(parentCode)) {
                ((List<Map<String, Object>>) nodeMap.get(parentCode).get("children")).add(node);
            } else {
                roots.add(node);
            }
        }
        return roots;
    }

    private boolean containsCode(String ancestors, String code) {
        if (ancestors == null || ancestors.isBlank() || code == null) {
            return false;
        }
        for (String part : ancestors.split(",")) {
            if (code.equals(part.trim())) {
                return true;
            }
        }
        return false;
    }

    private String requireCode(Object val, String msg) {
        String s = requireStr(val, msg).toUpperCase(Locale.ROOT);
        if (!s.matches("^[A-Z0-9_\\-]{2,64}$")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "编码仅支持 2-64 位大写字母、数字、下划线或短横线");
        }
        return s;
    }

    private String requireStr(Object val, String msg) {
        String s = trimToNull(val);
        if (s == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, msg);
        }
        return s;
    }

    private String trimToNull(Object val) {
        if (val == null) return null;
        String s = String.valueOf(val).trim();
        return s.isEmpty() ? null : s;
    }

    private String strOr(Object val, String def) {
        String s = trimToNull(val);
        return s != null ? s : def;
    }

    private int intOr(Object val, int def) {
        if (val == null) return def;
        try {
            return Integer.parseInt(String.valueOf(val).trim());
        } catch (Exception e) {
            return def;
        }
    }

    private String normalizeType(Object val) {
        String t = strOr(val, "DEPOT").toUpperCase(Locale.ROOT);
        if (!VALID_TYPES.contains(t)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "无效部门类型: " + t + "（支持 GROUP / COMPANY / DEPOT / TEAM）");
        }
        return t;
    }

    private String normalizeStatus(Object val) {
        String s = strOr(val, "ACTIVE").toUpperCase(Locale.ROOT);
        return "DISABLED".equals(s) ? "DISABLED" : "ACTIVE";
    }

    public record OrgHierarchy(String deptCode, String deptName, String groupName, String companyName) {}
}
