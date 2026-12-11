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
 * 行业域字典配置服务（sys_industry_domain）：
 * 支撑系统管理页「行业域管理」CRUD，以及元本体/沙盘/萃取工作台动态加载行业域。
 */
@Service
@RequiredArgsConstructor
public class IndustryDomainService {

    private final JdbcTemplate jdbcTemplate;
    private final AuditLogService auditLogService;

    public Map<String, Object> listDomainOptions() {
        List<Map<String, Object>> items = jdbcTemplate.query(
                """
                SELECT domain_code, domain_name, description, sort_order, is_system, status
                FROM sys_industry_domain
                WHERE status = 'ACTIVE'
                ORDER BY sort_order ASC, id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("domainCode", rs.getString("domain_code"));
                    row.put("domainName", rs.getString("domain_name"));
                    row.put("description", rs.getString("description") != null ? rs.getString("description") : "");
                    row.put("sortOrder", rs.getInt("sort_order"));
                    row.put("isSystem", rs.getBoolean("is_system"));
                    row.put("status", rs.getString("status"));
                    return row;
                }
        );
        Map<String, String> labelMap = new LinkedHashMap<>();
        for (Map<String, Object> item : items) {
            labelMap.put(String.valueOf(item.get("domainCode")), String.valueOf(item.get("domainName")));
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("items", items);
        res.put("labelMap", labelMap);
        return res;
    }

    public List<Map<String, Object>> listAllDomains() {
        return jdbcTemplate.query(
                """
                SELECT d.id, d.domain_code, d.domain_name, d.description,
                       d.sort_order, d.is_system, d.status, d.created_at, d.updated_at,
                       (SELECT COUNT(*) FROM onto_object_type t WHERE t.industry_domain = d.domain_code) AS object_type_count,
                       (SELECT COUNT(*) FROM simulation_strategy s WHERE s.industry_domain = d.domain_code) AS sim_count
                FROM sys_industry_domain d
                ORDER BY d.sort_order ASC, d.id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("domainCode", rs.getString("domain_code"));
                    row.put("domainName", rs.getString("domain_name"));
                    row.put("description", rs.getString("description") != null ? rs.getString("description") : "");
                    row.put("sortOrder", rs.getInt("sort_order"));
                    row.put("isSystem", rs.getBoolean("is_system"));
                    row.put("status", rs.getString("status"));
                    row.put("objectTypeCount", rs.getLong("object_type_count"));
                    row.put("simCount", rs.getLong("sim_count"));
                    row.put("updatedAt", rs.getObject("updated_at") != null ? rs.getObject("updated_at").toString() : null);
                    return row;
                }
        );
    }

    @Transactional
    public Map<String, Object> createDomain(Map<String, Object> payload, UserContext ctx) {
        String domainCode = requireCode(payload.get("domainCode"), "行业域编码 domainCode 不能为空");
        String domainName = requireStr(payload.get("domainName"), "行业域名称 domainName 不能为空");
        String description = strOr(payload.get("description"), "");
        int sortOrder = intOr(payload.get("sortOrder"), 50);
        String status = normalizeStatus(payload.get("status"));

        Long exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_industry_domain WHERE domain_code = ?",
                Long.class,
                domainCode
        );
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "行业域编码 [" + domainCode + "] 已存在");
        }

        jdbcTemplate.update(
                """
                INSERT INTO sys_industry_domain (
                    domain_code, domain_name, description, sort_order, is_system, status
                ) VALUES (?, ?, ?, ?, FALSE, ?)
                """,
                domainCode, domainName, description, sortOrder, status
        );

        auditLogService.recordAllowed(
                ctx,
                "CONFIG_PUBLISH",
                "DOMAIN:" + domainCode,
                String.format("%s 新建行业域 [%s - %s]", ctx.getDisplayName(), domainCode, domainName),
                List.of(),
                Map.of("action", "CREATE", "domainCode", domainCode, "domainName", domainName)
        );
        return findByCode(domainCode);
    }

    @Transactional
    public Map<String, Object> updateDomain(String domainCode, Map<String, Object> payload, UserContext ctx) {
        Map<String, Object> existing = findByCode(domainCode);
        String domainName = payload.containsKey("domainName")
                ? requireStr(payload.get("domainName"), "行业域名称 domainName 不能为空")
                : String.valueOf(existing.get("domainName"));
        String description = payload.containsKey("description")
                ? strOr(payload.get("description"), "")
                : strOr(existing.get("description"), "");
        int sortOrder = payload.containsKey("sortOrder")
                ? intOr(payload.get("sortOrder"), 50)
                : ((Number) existing.get("sortOrder")).intValue();
        String status = payload.containsKey("status")
                ? normalizeStatus(payload.get("status"))
                : String.valueOf(existing.get("status"));

        if ("GENERAL".equals(domainCode) && !"ACTIVE".equals(status)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "内置通用行业域 GENERAL 不允许停用");
        }

        jdbcTemplate.update(
                """
                UPDATE sys_industry_domain
                SET domain_name = ?, description = ?, sort_order = ?, status = ?, updated_at = NOW()
                WHERE domain_code = ?
                """,
                domainName, description, sortOrder, status, domainCode
        );

        auditLogService.recordAllowed(
                ctx,
                "CONFIG_PUBLISH",
                "DOMAIN:" + domainCode,
                String.format("%s 更新行业域 [%s - %s]（状态：%s）", ctx.getDisplayName(), domainCode, domainName, status),
                List.of(),
                Map.of("action", "UPDATE", "domainCode", domainCode, "status", status)
        );
        return findByCode(domainCode);
    }

    @Transactional
    public void deleteDomain(String domainCode, UserContext ctx) {
        Map<String, Object> existing = findByCode(domainCode);
        if (Boolean.TRUE.equals(existing.get("isSystem"))) {
            throw new BizException(ErrorCode.BAD_REQUEST, "内置系统行业域 [" + domainCode + "] 不可删除");
        }
        Long typeCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM onto_object_type WHERE industry_domain = ?", Long.class, domainCode);
        Long simCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM simulation_strategy WHERE industry_domain = ?", Long.class, domainCode);
        Long instCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM onto_object_instance WHERE industry_domain = ?", Long.class, domainCode);
        long totalRefs = (typeCount != null ? typeCount : 0) + (simCount != null ? simCount : 0) + (instCount != null ? instCount : 0);
        if (totalRefs > 0) {
            throw new BizException(
                    ErrorCode.CONFLICT,
                    "行业域 [" + domainCode + "] 已被 " + totalRefs + " 项元本体/沙盘/实例引用，请先迁移或改为停用"
            );
        }

        jdbcTemplate.update("DELETE FROM sys_industry_domain WHERE domain_code = ?", domainCode);

        auditLogService.recordAllowed(
                ctx,
                "CONFIG_PUBLISH",
                "DOMAIN:" + domainCode,
                String.format("%s 删除行业域 [%s - %s]", ctx.getDisplayName(), domainCode, existing.get("domainName")),
                List.of(),
                Map.of("action", "DELETE", "domainCode", domainCode)
        );
    }

    public Map<String, Object> findByCode(String domainCode) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                """
                SELECT d.id, d.domain_code, d.domain_name, d.description,
                       d.sort_order, d.is_system, d.status, d.updated_at,
                       (SELECT COUNT(*) FROM onto_object_type t WHERE t.industry_domain = d.domain_code) AS object_type_count,
                       (SELECT COUNT(*) FROM simulation_strategy s WHERE s.industry_domain = d.domain_code) AS sim_count
                FROM sys_industry_domain d
                WHERE d.domain_code = ?
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("domainCode", rs.getString("domain_code"));
                    row.put("domainName", rs.getString("domain_name"));
                    row.put("description", rs.getString("description") != null ? rs.getString("description") : "");
                    row.put("sortOrder", rs.getInt("sort_order"));
                    row.put("isSystem", rs.getBoolean("is_system"));
                    row.put("status", rs.getString("status"));
                    row.put("objectTypeCount", rs.getLong("object_type_count"));
                    row.put("simCount", rs.getLong("sim_count"));
                    row.put("updatedAt", rs.getObject("updated_at") != null ? rs.getObject("updated_at").toString() : null);
                    return row;
                },
                domainCode
        );
        if (list.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到行业域: " + domainCode);
        }
        return list.get(0);
    }

    private String requireCode(Object val, String msg) {
        String s = requireStr(val, msg).toUpperCase(Locale.ROOT);
        if (!s.matches("^[A-Z0-9_\\-]{2,64}$")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "行业域编码仅支持 2-64 位大写字母、数字、下划线或短横线");
        }
        return s;
    }

    private String requireStr(Object val, String msg) {
        if (val == null || String.valueOf(val).trim().isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, msg);
        }
        return String.valueOf(val).trim();
    }

    private String strOr(Object val, String def) {
        if (val == null) return def;
        String s = String.valueOf(val).trim();
        return s.isEmpty() ? def : s;
    }

    private int intOr(Object val, int def) {
        if (val instanceof Number n) return n.intValue();
        if (val != null) {
            try {
                return Integer.parseInt(String.valueOf(val).trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    private String normalizeStatus(Object val) {
        String s = strOr(val, "ACTIVE").toUpperCase(Locale.ROOT);
        return "DISABLED".equals(s) ? "DISABLED" : "ACTIVE";
    }
}
