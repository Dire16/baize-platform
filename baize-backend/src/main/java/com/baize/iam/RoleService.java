package com.baize.iam;

import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.UserContext;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 角色与四维默认权限模板管理服务（sys_role）。
 */
@Service
@RequiredArgsConstructor
public class RoleService {

    private static final Set<String> VALID_CATEGORIES = Set.of("FRONTLINE", "SUPERVISOR", "ADMIN", "CUSTOM");
    private static final Set<String> VALID_SCOPES = Set.of("DEPOT", "OWNER_ONLY", "GROUP_READONLY", "ALL");

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final AuditLogService auditLogService;

    public List<Map<String, Object>> listRoleOptions() {
        return jdbcTemplate.query(
                """
                SELECT role_code, role_name, role_category, sod_readonly, is_system,
                       default_row_scope_mode, default_actions::text AS default_actions
                FROM sys_role
                WHERE status = 'ACTIVE'
                ORDER BY is_system DESC, id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("roleCode", rs.getString("role_code"));
                    row.put("roleName", rs.getString("role_name"));
                    row.put("roleCategory", rs.getString("role_category"));
                    row.put("sodReadonly", rs.getBoolean("sod_readonly"));
                    row.put("isSystem", rs.getBoolean("is_system"));
                    row.put("defaultRowScopeMode", rs.getString("default_row_scope_mode"));
                    row.put("defaultActions", parseStringList(rs.getString("default_actions")));
                    return row;
                }
        );
    }

    public List<Map<String, Object>> listAllRoles() {
        return jdbcTemplate.query(
                """
                SELECT r.id, r.role_code, r.role_name, r.role_category, r.description,
                       r.is_system, r.status,
                       r.default_menus::text AS default_menus,
                       r.default_datasources::text AS default_datasources,
                       r.default_row_scope_mode,
                       r.default_kb_ids::text AS default_kb_ids,
                       r.default_actions::text AS default_actions,
                       r.sod_readonly,
                       (SELECT COUNT(*) FROM sys_user_role ur WHERE ur.role_code = r.role_code) AS user_count
                FROM sys_role r
                ORDER BY r.is_system DESC, r.id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("roleCode", rs.getString("role_code"));
                    row.put("roleName", rs.getString("role_name"));
                    row.put("roleCategory", rs.getString("role_category"));
                    row.put("description", rs.getString("description") != null ? rs.getString("description") : "");
                    row.put("isSystem", rs.getBoolean("is_system"));
                    row.put("status", rs.getString("status"));
                    row.put("defaultMenus", parseStringList(rs.getString("default_menus")));
                    row.put("defaultDatasources", parseStringList(rs.getString("default_datasources")));
                    row.put("defaultRowScopeMode", rs.getString("default_row_scope_mode"));
                    row.put("defaultKbIds", parseStringList(rs.getString("default_kb_ids")));
                    row.put("defaultActions", parseStringList(rs.getString("default_actions")));
                    row.put("sodReadonly", rs.getBoolean("sod_readonly"));
                    row.put("userCount", rs.getLong("user_count"));
                    return row;
                }
        );
    }

    @Transactional
    public Map<String, Object> createRole(Map<String, Object> payload, UserContext ctx) {
        String roleCode = requireCode(payload.get("roleCode"), "角色编码 roleCode 不能为空");
        String roleName = requireStr(payload.get("roleName"), "角色名称 roleName 不能为空");
        String roleCategory = normalizeCategory(payload.get("roleCategory"));
        String description = strOr(payload.get("description"), "");
        String status = normalizeStatus(payload.get("status"));
        List<String> defaultMenus = toStringList(payload.get("defaultMenus"));
        if (defaultMenus.isEmpty()) {
            defaultMenus = List.of("workspace");
        }
        List<String> defaultDatasources = toStringList(payload.get("defaultDatasources"));
        String defaultRowScopeMode = normalizeScope(payload.get("defaultRowScopeMode"));
        List<String> defaultKbIds = toStringList(payload.get("defaultKbIds"));
        List<String> defaultActions = toStringList(payload.get("defaultActions"));
        boolean sodReadonly = boolOr(payload.get("sodReadonly"), false);

        Long exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE role_code = ?",
                Long.class,
                roleCode
        );
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "角色编码 [" + roleCode + "] 已存在");
        }

        jdbcTemplate.update(
                """
                INSERT INTO sys_role (
                    role_code, role_name, role_category, description, is_system, status,
                    default_menus, default_datasources, default_row_scope_mode,
                    default_kb_ids, default_actions, sod_readonly
                ) VALUES (?, ?, ?, ?, FALSE, ?, ?::jsonb, ?::jsonb, ?, ?::jsonb, ?::jsonb, ?)
                """,
                roleCode, roleName, roleCategory, description, status,
                toJson(defaultMenus), toJson(defaultDatasources), defaultRowScopeMode,
                toJson(defaultKbIds), toJson(defaultActions), sodReadonly
        );

        auditLogService.recordAllowed(
                ctx,
                "IAM_ROLE_CHANGE",
                "ROLE:" + roleCode,
                String.format("%s 新建角色 [%s - %s]", ctx.getDisplayName(), roleCode, roleName),
                List.of(),
                Map.of("action", "CREATE", "roleCode", roleCode, "roleName", roleName, "menus", defaultMenus)
        );

        return findByCode(roleCode);
    }

    @Transactional
    public Map<String, Object> updateRole(String roleCode, Map<String, Object> payload, UserContext ctx) {
        Map<String, Object> existing = findByCode(roleCode);
        String roleName = requireStr(payload.get("roleName"), "角色名称 roleName 不能为空");
        String roleCategory = payload.containsKey("roleCategory")
                ? normalizeCategory(payload.get("roleCategory"))
                : String.valueOf(existing.get("roleCategory"));
        String description = payload.containsKey("description")
                ? strOr(payload.get("description"), "")
                : strOr(existing.get("description"), "");
        String status = payload.containsKey("status")
                ? normalizeStatus(payload.get("status"))
                : String.valueOf(existing.get("status"));

        @SuppressWarnings("unchecked")
        List<String> defaultMenus = payload.containsKey("defaultMenus")
                ? toStringList(payload.get("defaultMenus"))
                : (List<String>) existing.get("defaultMenus");
        @SuppressWarnings("unchecked")
        List<String> defaultDatasources = payload.containsKey("defaultDatasources")
                ? toStringList(payload.get("defaultDatasources"))
                : (List<String>) existing.get("defaultDatasources");
        String defaultRowScopeMode = payload.containsKey("defaultRowScopeMode")
                ? normalizeScope(payload.get("defaultRowScopeMode"))
                : String.valueOf(existing.get("defaultRowScopeMode"));
        @SuppressWarnings("unchecked")
        List<String> defaultKbIds = payload.containsKey("defaultKbIds")
                ? toStringList(payload.get("defaultKbIds"))
                : (List<String>) existing.get("defaultKbIds");
        @SuppressWarnings("unchecked")
        List<String> defaultActions = payload.containsKey("defaultActions")
                ? toStringList(payload.get("defaultActions"))
                : (List<String>) existing.get("defaultActions");
        boolean sodReadonly = payload.containsKey("sodReadonly")
                ? boolOr(payload.get("sodReadonly"), false)
                : Boolean.TRUE.equals(existing.get("sodReadonly"));

        // 防锁死保护：CONFIG_ADMIN 不可停用且必须保留 iam 菜单
        if ("CONFIG_ADMIN".equals(roleCode)) {
            if (!"ACTIVE".equals(status)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "内置超级管理员角色 CONFIG_ADMIN 不允许停用");
            }
            if (!defaultMenus.contains("iam")) {
                List<String> patched = new ArrayList<>(defaultMenus);
                patched.add("iam");
                defaultMenus = patched;
            }
        }

        jdbcTemplate.update(
                """
                UPDATE sys_role
                SET role_name = ?, role_category = ?, description = ?, status = ?,
                    default_menus = ?::jsonb, default_datasources = ?::jsonb,
                    default_row_scope_mode = ?, default_kb_ids = ?::jsonb,
                    default_actions = ?::jsonb, sod_readonly = ?, updated_at = NOW()
                WHERE role_code = ?
                """,
                roleName, roleCategory, description, status,
                toJson(defaultMenus), toJson(defaultDatasources), defaultRowScopeMode,
                toJson(defaultKbIds), toJson(defaultActions), sodReadonly, roleCode
        );

        // 同步刷新以该角色为主角色用户的冗余 role_name
        jdbcTemplate.update(
                "UPDATE sys_user_org SET role_name = ?, updated_at = NOW() WHERE role_code = ?",
                roleName, roleCode
        );

        auditLogService.recordAllowed(
                ctx,
                "IAM_ROLE_CHANGE",
                "ROLE:" + roleCode,
                String.format("%s 更新角色 [%s - %s] 四维默认权限模板", ctx.getDisplayName(), roleCode, roleName),
                List.of(),
                Map.of("action", "UPDATE", "roleCode", roleCode, "menus", defaultMenus, "sodReadonly", sodReadonly)
        );

        return findByCode(roleCode);
    }

    @Transactional
    public void deleteRole(String roleCode, UserContext ctx) {
        Map<String, Object> existing = findByCode(roleCode);
        if (Boolean.TRUE.equals(existing.get("isSystem"))) {
            throw new BizException(ErrorCode.BAD_REQUEST, "内置系统角色 [" + roleCode + "] 不可删除");
        }
        Long boundUsers = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user_role WHERE role_code = ?",
                Long.class,
                roleCode
        );
        if (boundUsers != null && boundUsers > 0) {
            throw new BizException(ErrorCode.CONFLICT, "角色 [" + roleCode + "] 仍绑定了 " + boundUsers + " 名用户，请先解绑后再删除");
        }

        jdbcTemplate.update("DELETE FROM sys_role WHERE role_code = ?", roleCode);

        auditLogService.recordAllowed(
                ctx,
                "IAM_ROLE_CHANGE",
                "ROLE:" + roleCode,
                String.format("%s 删除自定义角色 [%s - %s]", ctx.getDisplayName(), roleCode, existing.get("roleName")),
                List.of(),
                Map.of("action", "DELETE", "roleCode", roleCode)
        );
    }

    public Map<String, Object> findByCode(String roleCode) {
        List<Map<String, Object>> list = jdbcTemplate.query(
                """
                SELECT r.id, r.role_code, r.role_name, r.role_category, r.description,
                       r.is_system, r.status,
                       r.default_menus::text AS default_menus,
                       r.default_datasources::text AS default_datasources,
                       r.default_row_scope_mode,
                       r.default_kb_ids::text AS default_kb_ids,
                       r.default_actions::text AS default_actions,
                       r.sod_readonly,
                       (SELECT COUNT(*) FROM sys_user_role ur WHERE ur.role_code = r.role_code) AS user_count
                FROM sys_role r
                WHERE r.role_code = ?
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("roleCode", rs.getString("role_code"));
                    row.put("roleName", rs.getString("role_name"));
                    row.put("roleCategory", rs.getString("role_category"));
                    row.put("description", rs.getString("description") != null ? rs.getString("description") : "");
                    row.put("isSystem", rs.getBoolean("is_system"));
                    row.put("status", rs.getString("status"));
                    row.put("defaultMenus", parseStringList(rs.getString("default_menus")));
                    row.put("defaultDatasources", parseStringList(rs.getString("default_datasources")));
                    row.put("defaultRowScopeMode", rs.getString("default_row_scope_mode"));
                    row.put("defaultKbIds", parseStringList(rs.getString("default_kb_ids")));
                    row.put("defaultActions", parseStringList(rs.getString("default_actions")));
                    row.put("sodReadonly", rs.getBoolean("sod_readonly"));
                    row.put("userCount", rs.getLong("user_count"));
                    return row;
                },
                roleCode
        );
        if (list.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到角色: " + roleCode);
        }
        return list.get(0);
    }

    private String requireCode(Object val, String msg) {
        String s = requireStr(val, msg).toUpperCase(Locale.ROOT);
        if (!s.matches("^[A-Z0-9_\\-]{2,64}$")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "角色编码仅支持 2-64 位大写字母、数字、下划线或短横线");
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

    private String normalizeCategory(Object val) {
        String c = strOr(val, "CUSTOM").toUpperCase(Locale.ROOT);
        return VALID_CATEGORIES.contains(c) ? c : "CUSTOM";
    }

    private String normalizeScope(Object val) {
        String s = strOr(val, "DEPOT").toUpperCase(Locale.ROOT);
        return VALID_SCOPES.contains(s) ? s : "DEPOT";
    }

    private String normalizeStatus(Object val) {
        String s = strOr(val, "ACTIVE").toUpperCase(Locale.ROOT);
        return "DISABLED".equals(s) ? "DISABLED" : "ACTIVE";
    }

    private boolean boolOr(Object val, boolean def) {
        if (val == null) return def;
        if (val instanceof Boolean b) return b;
        return Boolean.parseBoolean(String.valueOf(val));
    }

    private List<String> toStringList(Object val) {
        if (val == null) return Collections.emptyList();
        if (val instanceof Collection<?> col) {
            LinkedHashSet<String> set = new LinkedHashSet<>();
            for (Object o : col) {
                if (o != null && !String.valueOf(o).trim().isEmpty()) {
                    set.add(String.valueOf(o).trim());
                }
            }
            return new ArrayList<>(set);
        }
        return Collections.emptyList();
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }
}
