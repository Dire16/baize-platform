package com.baize.iam;

import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.TemporaryGrant;
import com.baize.security.UserContext;
import com.baize.security.UserOrgRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * 用户账号与多角色/ABAC数据域绑定管理服务。
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private static final String DEFAULT_INIT_PASSWORD = "Baize@2026";

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final PasswordEncoder passwordEncoder;
    private final DepartmentService departmentService;
    private final RoleService roleService;
    private final UserOrgRepository userOrgRepository;
    private final AuditLogService auditLogService;

    public List<Map<String, Object>> listUserOptions(String deptCode, String roleCode) {
        List<String> subtree = (deptCode != null && !deptCode.isBlank())
                ? departmentService.getSubtreeDeptCodes(deptCode.trim())
                : List.of();

        List<Map<String, Object>> all = jdbcTemplate.query(
                """
                SELECT u.user_code, u.username, u.display_name, u.dept_code, u.depot_id, u.depot_name,
                       u.role_code, u.role_name, u.job_title, u.avatar_badge
                FROM sys_user_org u
                WHERE u.status = 'ACTIVE'
                ORDER BY u.id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("userCode", rs.getString("user_code"));
                    m.put("username", rs.getString("username"));
                    m.put("displayName", rs.getString("display_name"));
                    String dCode = rs.getString("dept_code") != null ? rs.getString("dept_code") : rs.getString("depot_id");
                    m.put("deptCode", dCode);
                    m.put("depotName", rs.getString("depot_name"));
                    m.put("roleCode", rs.getString("role_code"));
                    m.put("roleName", rs.getString("role_name"));
                    m.put("jobTitle", rs.getString("job_title"));
                    m.put("avatarBadge", rs.getString("avatar_badge"));
                    return m;
                }
        );

        Map<String, Set<String>> userRoleMap = loadUserRoleCodeMap();
        return all.stream()
                .filter(u -> subtree.isEmpty() || subtree.contains(String.valueOf(u.get("deptCode"))))
                .filter(u -> roleCode == null || roleCode.isBlank()
                        || userRoleMap.getOrDefault(String.valueOf(u.get("userCode")), Set.of()).contains(roleCode.trim()))
                .toList();
    }

    public List<Map<String, Object>> listUsers(String keyword, String deptCode, String roleCode, String status) {
        List<String> subtree = (deptCode != null && !deptCode.isBlank())
                ? departmentService.getSubtreeDeptCodes(deptCode.trim())
                : List.of();

        Map<String, List<Map<String, Object>>> rolesByUser = loadUserRoleDetailsMap();

        List<Map<String, Object>> rows = jdbcTemplate.query(
                """
                SELECT u.id, u.user_code, u.username, u.display_name, u.role_code, u.role_name,
                       u.group_name, u.company_name, u.dept_code, u.depot_id, u.depot_name,
                       u.job_title, u.phone, u.email, u.avatar_badge, u.status,
                       u.must_change_password, u.last_login_at, u.login_fail_count, u.locked_until,
                       u.is_demo_preset, u.created_at,
                       p.inherit_role_policy,
                       p.allowed_menus::text AS allowed_menus,
                       p.allowed_datasources::text AS allowed_datasources,
                       p.allowed_depot_ids::text AS allowed_depot_ids,
                       p.row_scope_mode,
                       p.allowed_kb_ids::text AS allowed_kb_ids,
                       p.allowed_actions::text AS allowed_actions,
                       p.sod_readonly,
                       p.temp_grants::text AS temp_grants
                FROM sys_user_org u
                LEFT JOIN sys_perm_policy p ON u.user_code = p.user_code
                ORDER BY u.id ASC
                """,
                (rs, rowNum) -> {
                    String uCode = rs.getString("user_code");
                    String dCode = rs.getString("dept_code") != null && !rs.getString("dept_code").isBlank()
                            ? rs.getString("dept_code") : rs.getString("depot_id");
                    List<Map<String, Object>> boundRoles = rolesByUser.getOrDefault(uCode, List.of());
                    List<String> roleCodes = boundRoles.stream().map(r -> String.valueOf(r.get("roleCode"))).toList();
                    List<String> roleNames = boundRoles.stream().map(r -> String.valueOf(r.get("roleName"))).toList();
                    if (roleCodes.isEmpty() && rs.getString("role_code") != null) {
                        roleCodes = List.of(rs.getString("role_code"));
                        roleNames = List.of(rs.getString("role_name"));
                    }

                    Timestamp lockedTs = rs.getTimestamp("locked_until");
                    boolean isLocked = lockedTs != null && lockedTs.toInstant().isAfter(Instant.now());
                    Boolean inheritObj = (Boolean) rs.getObject("inherit_role_policy");

                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getLong("id"));
                    m.put("userCode", uCode);
                    m.put("username", rs.getString("username"));
                    m.put("displayName", rs.getString("display_name"));
                    m.put("roleCode", rs.getString("role_code"));
                    m.put("roleName", rs.getString("role_name"));
                    m.put("roleCodes", roleCodes);
                    m.put("roleNames", roleNames);
                    m.put("groupName", rs.getString("group_name"));
                    m.put("companyName", rs.getString("company_name"));
                    m.put("deptCode", dCode);
                    m.put("depotId", rs.getString("depot_id"));
                    m.put("depotName", rs.getString("depot_name"));
                    m.put("jobTitle", rs.getString("job_title"));
                    m.put("phone", rs.getString("phone") != null ? rs.getString("phone") : "");
                    m.put("email", rs.getString("email") != null ? rs.getString("email") : "");
                    m.put("avatarBadge", rs.getString("avatar_badge"));
                    m.put("status", rs.getString("status"));
                    m.put("mustChangePassword", rs.getBoolean("must_change_password"));
                    m.put("lastLoginAt", rs.getTimestamp("last_login_at") != null ? rs.getTimestamp("last_login_at").toInstant().toString() : null);
                    m.put("loginFailCount", rs.getInt("login_fail_count"));
                    m.put("locked", isLocked);
                    m.put("isDemoPreset", rs.getBoolean("is_demo_preset"));
                    m.put("inheritRolePolicy", inheritObj == null || inheritObj);
                    m.put("allowedMenus", parseStringList(rs.getString("allowed_menus")));
                    m.put("allowedDatasources", parseStringList(rs.getString("allowed_datasources")));
                    m.put("allowedDepotIds", parseStringList(rs.getString("allowed_depot_ids")));
                    m.put("rowScopeMode", rs.getString("row_scope_mode") != null ? rs.getString("row_scope_mode") : "DEPOT");
                    m.put("allowedKbIds", parseStringList(rs.getString("allowed_kb_ids")));
                    m.put("allowedActions", parseStringList(rs.getString("allowed_actions")));
                    m.put("sodReadonly", rs.getBoolean("sod_readonly"));
                    m.put("tempGrants", parseMapList(rs.getString("temp_grants")));
                    return m;
                }
        );

        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        String rFilter = roleCode != null ? roleCode.trim() : "";
        String sFilter = status != null ? status.trim().toUpperCase(Locale.ROOT) : "";

        return rows.stream().filter(u -> {
            if (!subtree.isEmpty() && !subtree.contains(String.valueOf(u.get("deptCode")))) {
                return false;
            }
            if (!rFilter.isEmpty()) {
                @SuppressWarnings("unchecked")
                List<String> rc = (List<String>) u.get("roleCodes");
                if (rc == null || !rc.contains(rFilter)) {
                    return false;
                }
            }
            if (!sFilter.isEmpty() && !"ALL".equals(sFilter) && !sFilter.equalsIgnoreCase(String.valueOf(u.get("status")))) {
                return false;
            }
            if (!kw.isEmpty()) {
                String joined = (String.valueOf(u.get("username")) + " "
                        + String.valueOf(u.get("userCode")) + " "
                        + String.valueOf(u.get("displayName")) + " "
                        + String.valueOf(u.get("depotName")) + " "
                        + String.valueOf(u.get("jobTitle")) + " "
                        + String.valueOf(u.get("phone"))).toLowerCase(Locale.ROOT);
                return joined.contains(kw);
            }
            return true;
        }).toList();
    }

    @Transactional
    public Map<String, Object> createUser(Map<String, Object> payload, UserContext ctx) {
        String username = requireStr(payload.get("username"), "登录账号 username 不能为空").toLowerCase(Locale.ROOT);
        if (!username.matches("^[a-z0-9._\\-]{2,64}$")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "登录账号仅支持 2-64 位小写字母、数字、点、下划线或短横线");
        }
        String displayName = requireStr(payload.get("displayName"), "员工姓名 displayName 不能为空");
        String userCode = trimToNull(payload.get("userCode"));
        if (userCode == null) {
            userCode = "EMP_" + username.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "_");
        } else {
            userCode = userCode.toUpperCase(Locale.ROOT);
        }
        String deptCode = requireStr(payload.get("deptCode"), "请选择所属部门");
        List<String> roleCodes = toStringList(payload.get("roleCodes"));
        if (roleCodes.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请至少为用户分配一个角色");
        }
        String rawPassword = trimToNull(payload.get("password"));
        if (rawPassword == null) {
            rawPassword = DEFAULT_INIT_PASSWORD;
        }
        if (rawPassword.length() < 6) {
            throw new BizException(ErrorCode.BAD_REQUEST, "初始密码长度至少 6 位");
        }

        // 唯一性检查
        Long dupUser = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user_org WHERE user_code = ? OR LOWER(username) = LOWER(?)",
                Long.class,
                userCode, username
        );
        if (dupUser != null && dupUser > 0) {
            throw new BizException(ErrorCode.CONFLICT, "员工编码 [" + userCode + "] 或登录账号 [" + username + "] 已存在");
        }

        DepartmentService.OrgHierarchy org = departmentService.resolveOrgHierarchy(deptCode);
        Map<String, Object> primaryRole = roleService.findByCode(roleCodes.get(0));
        for (String rc : roleCodes) {
            roleService.findByCode(rc);
        }

        String jobTitle = strOr(payload.get("jobTitle"), String.valueOf(primaryRole.get("roleName")));
        String phone = strOr(payload.get("phone"), "");
        String email = strOr(payload.get("email"), "");
        String avatarBadge = strOr(payload.get("avatarBadge"), displayName.substring(0, 1));
        String status = normalizeStatus(payload.get("status"));
        boolean isDemoPreset = boolOr(payload.get("isDemoPreset"), false);
        boolean mustChangePassword = boolOr(payload.get("mustChangePassword"), false);
        boolean inheritRolePolicy = boolOr(payload.get("inheritRolePolicy"), true);

        List<String> allowedDepotIds = toStringList(payload.get("allowedDepotIds"));
        if (allowedDepotIds.isEmpty()) {
            String primaryScope = String.valueOf(primaryRole.get("defaultRowScopeMode"));
            allowedDepotIds = "ALL".equals(primaryScope) ? List.of("ALL") : List.of(deptCode);
        }
        List<Map<String, Object>> tempGrants = validatedGrants(payload.get("tempGrants"));

        String passwordHash = passwordEncoder.encode(rawPassword);

        jdbcTemplate.update(
                """
                INSERT INTO sys_user_org (
                    user_code, username, password_hash, display_name, role_code, role_name,
                    group_name, company_name, dept_code, depot_id, depot_name,
                    job_title, phone, email, avatar_badge, status,
                    must_change_password, is_demo_preset
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                userCode, username, passwordHash, displayName,
                String.valueOf(primaryRole.get("roleCode")), String.valueOf(primaryRole.get("roleName")),
                org.groupName(), org.companyName(), org.deptCode(), org.deptCode(), org.deptName(),
                jobTitle, phone, email, avatarBadge, status,
                mustChangePassword, isDemoPreset
        );

        saveUserRoles(userCode, roleCodes);

        // 写入策略表（默认继承角色模板，同时保存个人 ABAC 部门范围与临时授权）
        List<String> overrideMenus = inheritRolePolicy ? toStringList(primaryRole.get("defaultMenus")) : toStringList(payload.get("allowedMenus"));
        List<String> overrideDs = inheritRolePolicy ? toStringList(primaryRole.get("defaultDatasources")) : toStringList(payload.get("allowedDatasources"));
        String overrideScope = inheritRolePolicy ? String.valueOf(primaryRole.get("defaultRowScopeMode")) : strOr(payload.get("rowScopeMode"), "DEPOT");
        List<String> overrideKb = inheritRolePolicy ? toStringList(primaryRole.get("defaultKbIds")) : toStringList(payload.get("allowedKbIds"));
        List<String> overrideAct = inheritRolePolicy ? toStringList(primaryRole.get("defaultActions")) : toStringList(payload.get("allowedActions"));
        boolean overrideSod = inheritRolePolicy ? Boolean.TRUE.equals(primaryRole.get("sodReadonly")) : boolOr(payload.get("sodReadonly"), false);

        jdbcTemplate.update(
                """
                INSERT INTO sys_perm_policy (
                    user_code, inherit_role_policy, allowed_menus, allowed_datasources,
                    allowed_depot_ids, row_scope_mode, allowed_kb_ids, allowed_actions,
                    sod_readonly, temp_grants, updated_by
                ) VALUES (?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?, ?::jsonb, ?::jsonb, ?, ?::jsonb, ?)
                """,
                userCode, inheritRolePolicy, toJson(overrideMenus), toJson(overrideDs),
                toJson(allowedDepotIds), overrideScope, toJson(overrideKb), toJson(overrideAct),
                overrideSod, toJson(tempGrants), ctx.getUserCode()
        );

        auditLogService.recordAllowed(
                ctx,
                "IAM_USER_CHANGE",
                "USER:" + userCode,
                String.format("%s 新建员工账号 [%s / %s]（部门：%s，角色：%s）",
                        ctx.getDisplayName(), displayName, username, org.deptName(), String.join(",", roleCodes)),
                List.of(),
                Map.of("action", "CREATE", "userCode", userCode, "username", username, "deptCode", deptCode, "roleCodes", roleCodes)
        );

        return findUserDetail(userCode);
    }

    @Transactional
    public Map<String, Object> updateUser(String userCode, Map<String, Object> payload, UserContext ctx) {
        Map<String, Object> existing = findUserDetail(userCode);
        String displayName = requireStr(payload.get("displayName"), "员工姓名 displayName 不能为空");
        String deptCode = payload.containsKey("deptCode")
                ? requireStr(payload.get("deptCode"), "所属部门不能为空")
                : String.valueOf(existing.get("deptCode"));
        @SuppressWarnings("unchecked")
        List<String> roleCodes = payload.containsKey("roleCodes")
                ? toStringList(payload.get("roleCodes"))
                : (List<String>) existing.get("roleCodes");
        if (roleCodes.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请至少保留一个角色");
        }

        // 防锁死检查：不可移除最后一个启用管理员的 CONFIG_ADMIN 角色
        @SuppressWarnings("unchecked")
        List<String> prevRoles = (List<String>) existing.get("roleCodes");
        if (prevRoles.contains("CONFIG_ADMIN") && !roleCodes.contains("CONFIG_ADMIN")) {
            assertNotLastActiveAdmin(userCode);
        }

        DepartmentService.OrgHierarchy org = departmentService.resolveOrgHierarchy(deptCode);
        Map<String, Object> primaryRole = roleService.findByCode(roleCodes.get(0));
        for (String rc : roleCodes) {
            roleService.findByCode(rc);
        }

        String jobTitle = payload.containsKey("jobTitle") ? strOr(payload.get("jobTitle"), String.valueOf(primaryRole.get("roleName"))) : strOr(existing.get("jobTitle"), "");
        String phone = payload.containsKey("phone") ? strOr(payload.get("phone"), "") : strOr(existing.get("phone"), "");
        String email = payload.containsKey("email") ? strOr(payload.get("email"), "") : strOr(existing.get("email"), "");
        String avatarBadge = payload.containsKey("avatarBadge") ? strOr(payload.get("avatarBadge"), displayName.substring(0, 1)) : strOr(existing.get("avatarBadge"), displayName.substring(0, 1));
        boolean isDemoPreset = payload.containsKey("isDemoPreset") ? boolOr(payload.get("isDemoPreset"), false) : Boolean.TRUE.equals(existing.get("isDemoPreset"));
        boolean inheritRolePolicy = payload.containsKey("inheritRolePolicy") ? boolOr(payload.get("inheritRolePolicy"), true) : Boolean.TRUE.equals(existing.get("inheritRolePolicy"));

        @SuppressWarnings("unchecked")
        List<String> allowedDepotIds = payload.containsKey("allowedDepotIds")
                ? toStringList(payload.get("allowedDepotIds"))
                : (List<String>) existing.get("allowedDepotIds");
        if (allowedDepotIds.isEmpty()) {
            allowedDepotIds = List.of(deptCode);
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> tempGrants = payload.containsKey("tempGrants")
                ? validatedGrants(payload.get("tempGrants"))
                : (List<Map<String, Object>>) existing.get("tempGrants");

        jdbcTemplate.update(
                """
                UPDATE sys_user_org
                SET display_name = ?, role_code = ?, role_name = ?,
                    group_name = ?, company_name = ?, dept_code = ?, depot_id = ?, depot_name = ?,
                    job_title = ?, phone = ?, email = ?, avatar_badge = ?,
                    is_demo_preset = ?, updated_at = NOW()
                WHERE user_code = ?
                """,
                displayName, String.valueOf(primaryRole.get("roleCode")), String.valueOf(primaryRole.get("roleName")),
                org.groupName(), org.companyName(), org.deptCode(), org.deptCode(), org.deptName(),
                jobTitle, phone, email, avatarBadge, isDemoPreset, userCode
        );

        saveUserRoles(userCode, roleCodes);

        if (inheritRolePolicy) {
            jdbcTemplate.update(
                    """
                    UPDATE sys_perm_policy
                    SET inherit_role_policy = TRUE, allowed_depot_ids = ?::jsonb, temp_grants = ?::jsonb,
                        updated_by = ?, updated_at = NOW()
                    WHERE user_code = ?
                    """,
                    toJson(allowedDepotIds), toJson(tempGrants), ctx.getUserCode(), userCode
            );
        } else {
            @SuppressWarnings("unchecked")
            List<String> menus = payload.containsKey("allowedMenus") ? toStringList(payload.get("allowedMenus")) : (List<String>) existing.get("allowedMenus");
            @SuppressWarnings("unchecked")
            List<String> ds = payload.containsKey("allowedDatasources") ? toStringList(payload.get("allowedDatasources")) : (List<String>) existing.get("allowedDatasources");
            String scope = payload.containsKey("rowScopeMode") ? strOr(payload.get("rowScopeMode"), "DEPOT") : strOr(existing.get("rowScopeMode"), "DEPOT");
            @SuppressWarnings("unchecked")
            List<String> kbs = payload.containsKey("allowedKbIds") ? toStringList(payload.get("allowedKbIds")) : (List<String>) existing.get("allowedKbIds");
            @SuppressWarnings("unchecked")
            List<String> acts = payload.containsKey("allowedActions") ? toStringList(payload.get("allowedActions")) : (List<String>) existing.get("allowedActions");
            boolean sod = payload.containsKey("sodReadonly") ? boolOr(payload.get("sodReadonly"), false) : Boolean.TRUE.equals(existing.get("sodReadonly"));

            jdbcTemplate.update(
                    """
                    UPDATE sys_perm_policy
                    SET inherit_role_policy = FALSE, allowed_menus = ?::jsonb, allowed_datasources = ?::jsonb,
                        allowed_depot_ids = ?::jsonb, row_scope_mode = ?, allowed_kb_ids = ?::jsonb,
                        allowed_actions = ?::jsonb, sod_readonly = ?, temp_grants = ?::jsonb,
                        updated_by = ?, updated_at = NOW()
                    WHERE user_code = ?
                    """,
                    toJson(menus), toJson(ds), toJson(allowedDepotIds), scope,
                    toJson(kbs), toJson(acts), sod, toJson(tempGrants), ctx.getUserCode(), userCode
            );
        }

        auditLogService.recordAllowed(
                ctx,
                "IAM_USER_CHANGE",
                "USER:" + userCode,
                String.format("%s 更新员工 [%s] 组织与权限（部门：%s，角色：%s）",
                        ctx.getDisplayName(), displayName, org.deptName(), String.join(",", roleCodes)),
                List.of(),
                Map.of("action", "UPDATE", "userCode", userCode, "deptCode", deptCode, "roleCodes", roleCodes)
        );

        return findUserDetail(userCode);
    }

    @Transactional
    public Map<String, Object> updateUserStatus(String userCode, String status, UserContext ctx) {
        Map<String, Object> existing = findUserDetail(userCode);
        String nextStatus = normalizeStatus(status);
        if ("DISABLED".equals(nextStatus)) {
            if (userCode.equals(ctx.getUserCode())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "不允许禁用当前正在登录的本人账号");
            }
            @SuppressWarnings("unchecked")
            List<String> roles = (List<String>) existing.get("roleCodes");
            if (roles != null && roles.contains("CONFIG_ADMIN")) {
                assertNotLastActiveAdmin(userCode);
            }
        }

        jdbcTemplate.update(
                """
                UPDATE sys_user_org
                SET status = ?,
                    login_fail_count = CASE WHEN ? = 'ACTIVE' THEN 0 ELSE login_fail_count END,
                    locked_until = CASE WHEN ? = 'ACTIVE' THEN NULL ELSE locked_until END,
                    updated_at = NOW()
                WHERE user_code = ?
                """,
                nextStatus, nextStatus, nextStatus, userCode
        );

        auditLogService.recordAllowed(
                ctx,
                "IAM_USER_CHANGE",
                "USER:" + userCode,
                String.format("%s 将账号 [%s - %s] 状态调整为 %s",
                        ctx.getDisplayName(), userCode, existing.get("displayName"), nextStatus),
                List.of(),
                Map.of("action", "STATUS_CHANGE", "userCode", userCode, "status", nextStatus)
        );

        return findUserDetail(userCode);
    }

    @Transactional
    public Map<String, Object> resetPassword(String userCode, String newPassword, UserContext ctx) {
        Map<String, Object> existing = findUserDetail(userCode);
        String targetPass = (newPassword == null || newPassword.isBlank()) ? DEFAULT_INIT_PASSWORD : newPassword.trim();
        if (targetPass.length() < 6) {
            throw new BizException(ErrorCode.BAD_REQUEST, "重置密码长度至少 6 位");
        }
        String hash = passwordEncoder.encode(targetPass);
        userOrgRepository.updatePasswordHash(userCode, hash, true);

        auditLogService.recordAllowed(
                ctx,
                "IAM_USER_CHANGE",
                "USER:" + userCode,
                String.format("%s 重置了账号 [%s - %s] 的登录密码并解除锁定",
                        ctx.getDisplayName(), userCode, existing.get("displayName")),
                List.of(),
                Map.of("action", "RESET_PASSWORD", "userCode", userCode)
        );

        return Map.of("reset", true, "userCode", userCode, "mustChangePassword", true);
    }

    @Transactional
    public void deleteUser(String userCode, UserContext ctx) {
        Map<String, Object> existing = findUserDetail(userCode);
        if (userCode.equals(ctx.getUserCode())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不允许删除当前登录的本人账号");
        }
        if (Boolean.TRUE.equals(existing.get("isDemoPreset"))) {
            throw new BizException(ErrorCode.BAD_REQUEST, "演示预设账号不允许删除，可先取消演示标记或选择禁用");
        }
        @SuppressWarnings("unchecked")
        List<String> roles = (List<String>) existing.get("roleCodes");
        if (roles != null && roles.contains("CONFIG_ADMIN")) {
            assertNotLastActiveAdmin(userCode);
        }

        jdbcTemplate.update("DELETE FROM sys_user_org WHERE user_code = ?", userCode);

        auditLogService.recordAllowed(
                ctx,
                "IAM_USER_CHANGE",
                "USER:" + userCode,
                String.format("%s 删除员工账号 [%s - %s]", ctx.getDisplayName(), userCode, existing.get("displayName")),
                List.of(),
                Map.of("action", "DELETE", "userCode", userCode)
        );
    }

    public UserContext getEffectivePermissions(String userCode) {
        return userOrgRepository.findAnyByUserCode(userCode)
                .orElseThrow(() -> new BizException(ErrorCode.USER_NOT_FOUND, "未找到用户: " + userCode));
    }

    private Map<String, Object> findUserDetail(String userCode) {
        return listUsers(null, null, null, null).stream()
                .filter(u -> userCode.equals(u.get("userCode")))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.USER_NOT_FOUND, "未找到用户: " + userCode));
    }

    private void saveUserRoles(String userCode, List<String> roleCodes) {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_code = ?", userCode);
        for (int i = 0; i < roleCodes.size(); i++) {
            jdbcTemplate.update(
                    "INSERT INTO sys_user_role (user_code, role_code, is_primary) VALUES (?, ?, ?)",
                    userCode, roleCodes.get(i), i == 0
            );
        }
    }

    private void assertNotLastActiveAdmin(String targetUserCode) {
        Long otherAdmins = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(DISTINCT u.user_code)
                FROM sys_user_org u
                JOIN sys_user_role ur ON u.user_code = ur.user_code
                WHERE u.status = 'ACTIVE' AND ur.role_code = 'CONFIG_ADMIN' AND u.user_code <> ?
                """,
                Long.class,
                targetUserCode
        );
        if (otherAdmins == null || otherAdmins == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "系统至少需要保留一名启用状态的配置管理员（CONFIG_ADMIN）");
        }
    }

    private Map<String, Set<String>> loadUserRoleCodeMap() {
        Map<String, Set<String>> map = new HashMap<>();
        jdbcTemplate.query(
                "SELECT user_code, role_code FROM sys_user_role",
                rs -> {
                    map.computeIfAbsent(rs.getString("user_code"), k -> new LinkedHashSet<>()).add(rs.getString("role_code"));
                }
        );
        return map;
    }

    private Map<String, List<Map<String, Object>>> loadUserRoleDetailsMap() {
        Map<String, List<Map<String, Object>>> map = new HashMap<>();
        jdbcTemplate.query(
                """
                SELECT ur.user_code, r.role_code, r.role_name, ur.is_primary
                FROM sys_user_role ur
                JOIN sys_role r ON ur.role_code = r.role_code
                ORDER BY ur.is_primary DESC, r.id ASC
                """,
                rs -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("roleCode", rs.getString("role_code"));
                    item.put("roleName", rs.getString("role_name"));
                    item.put("isPrimary", rs.getBoolean("is_primary"));
                    map.computeIfAbsent(rs.getString("user_code"), k -> new ArrayList<>()).add(item);
                }
        );
        return map;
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

    private List<Map<String, Object>> validatedGrants(Object val) {
        if (val == null) return List.of();
        if (!(val instanceof Collection<?> items)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "临时授权应为列表");
        }
        var now = Instant.now();
        var result = new ArrayList<Map<String,Object>>();
        for (var item : items) {
            if (!(item instanceof Map<?, ?> grant) || !TemporaryGrant.active(grant.get("expiresAt"), now)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "临时授权需填写未来的到期时间，请使用带时区的 ISO 8601 格式");
            }
            var copy = new LinkedHashMap<String,Object>();
            grant.forEach((k,v) -> copy.put(String.valueOf(k), v));
            result.add(copy);
        }
        return result;
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private List<Map<String, Object>> parseMapList(String json) {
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
