package com.baize.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * 用户组织上下文与四维有效权限合成仓储：
 * 结合 sys_user_org + sys_user_role + sys_role + sys_perm_policy + sys_department
 * 实时计算每个用户的最终有效四维权限（支持多角色并集、部门子树自动向下覆盖与临时授权）。
 */
@Repository
@RequiredArgsConstructor
public class UserOrgRepository {

    private static final String BASE_SELECT = """
            SELECT u.user_code, u.username, u.display_name, u.role_code, u.role_name,
                   u.group_name, u.company_name, u.dept_code, u.depot_id, u.depot_name,
                   u.job_title, u.phone, u.email, u.avatar_badge,
                   u.must_change_password, u.is_demo_preset, u.status, u.locked_until,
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
            """;

    private static final Map<String, Integer> ROW_SCOPE_PRIORITY = Map.of(
            "OWNER_ONLY", 1,
            "DEPOT", 2,
            "GROUP_READONLY", 3,
            "ALL", 4
    );

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public List<UserContext> findAllActiveUsers() {
        List<RawUserPolicy> rows = jdbcTemplate.query(
                BASE_SELECT + " WHERE u.status = 'ACTIVE' ORDER BY u.id ASC",
                this::mapRawRow
        );
        return resolveBatch(rows);
    }

    public List<UserContext> findDemoPresetUsers() {
        List<RawUserPolicy> rows = jdbcTemplate.query(
                BASE_SELECT + " WHERE u.status = 'ACTIVE' AND u.is_demo_preset = TRUE ORDER BY u.id ASC",
                this::mapRawRow
        );
        return resolveBatch(rows);
    }

    /**
     * 用于 JWT 鉴权：仅返回状态为 ACTIVE 且当前未处于锁定状态的用户上下文。
     */
    public Optional<UserContext> findByUserCode(String userCode) {
        List<RawUserPolicy> rows = jdbcTemplate.query(
                BASE_SELECT + " WHERE u.user_code = ? AND u.status = 'ACTIVE' AND (u.locked_until IS NULL OR u.locked_until <= NOW())",
                this::mapRawRow,
                userCode
        );
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(resolveSingle(rows.get(0)));
    }

    /**
     * 用于管理员预览任意用户（含禁用状态）的有效四维权限。
     */
    public Optional<UserContext> findAnyByUserCode(String userCode) {
        List<RawUserPolicy> rows = jdbcTemplate.query(
                BASE_SELECT + " WHERE u.user_code = ?",
                this::mapRawRow,
                userCode
        );
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(resolveSingle(rows.get(0)));
    }

    /**
     * 登录查询：按 username（忽略大小写）或 user_code 精确查找凭据记录。
     */
    public Optional<AuthCredentialRecord> findAuthRecordByLoginId(String loginId) {
        if (loginId == null || loginId.isBlank()) {
            return Optional.empty();
        }
        String trimmed = loginId.trim();
        List<AuthCredentialRecord> list = jdbcTemplate.query(
                """
                SELECT user_code, username, display_name, password_hash, status,
                       login_fail_count, locked_until, is_demo_preset, must_change_password
                FROM sys_user_org
                WHERE LOWER(username) = LOWER(?) OR user_code = ?
                LIMIT 1
                """,
                (rs, rowNum) -> AuthCredentialRecord.builder()
                        .userCode(rs.getString("user_code"))
                        .username(rs.getString("username"))
                        .displayName(rs.getString("display_name"))
                        .passwordHash(rs.getString("password_hash"))
                        .status(rs.getString("status"))
                        .loginFailCount(rs.getInt("login_fail_count"))
                        .lockedUntil(toInstant(rs.getTimestamp("locked_until")))
                        .demoPreset(rs.getBoolean("is_demo_preset"))
                        .mustChangePassword(rs.getBoolean("must_change_password"))
                        .build(),
                trimmed, trimmed
        );
        return list.stream().findFirst();
    }

    public void recordLoginSuccess(String userCode) {
        jdbcTemplate.update(
                """
                UPDATE sys_user_org
                SET last_login_at = NOW(), login_fail_count = 0, locked_until = NULL, updated_at = NOW()
                WHERE user_code = ?
                """,
                userCode
        );
    }

    public void recordLoginFailure(String userCode, int newFailCount, Instant lockedUntil) {
        jdbcTemplate.update(
                """
                UPDATE sys_user_org
                SET login_fail_count = ?, locked_until = ?, updated_at = NOW()
                WHERE user_code = ?
                """,
                newFailCount,
                lockedUntil != null ? Timestamp.from(lockedUntil) : null,
                userCode
        );
    }

    public void updatePasswordHash(String userCode, String newHash, boolean mustChangePassword) {
        jdbcTemplate.update(
                """
                UPDATE sys_user_org
                SET password_hash = ?, must_change_password = ?, login_fail_count = 0, locked_until = NULL, updated_at = NOW()
                WHERE user_code = ?
                """,
                newHash, mustChangePassword, userCode
        );
    }

    private List<UserContext> resolveBatch(List<RawUserPolicy> rows) {
        if (rows.isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, List<RoleTemplate>> rolesByUser = loadActiveRolesByUsers();
        List<DeptNode> allDepts = loadActiveDepartments();
        List<UserContext> result = new ArrayList<>(rows.size());
        for (RawUserPolicy row : rows) {
            result.add(buildEffectiveContext(row, rolesByUser.getOrDefault(row.userCode, List.of()), allDepts));
        }
        return result;
    }

    private UserContext resolveSingle(RawUserPolicy row) {
        List<RoleTemplate> boundRoles = loadActiveRolesForUser(row.userCode);
        List<DeptNode> allDepts = loadActiveDepartments();
        return buildEffectiveContext(row, boundRoles, allDepts);
    }

    private UserContext buildEffectiveContext(RawUserPolicy row, List<RoleTemplate> boundRoles, List<DeptNode> allDepts) {
        List<String> roleCodes = new ArrayList<>();
        List<String> roleNames = new ArrayList<>();
        for (RoleTemplate rt : boundRoles) {
            roleCodes.add(rt.roleCode);
            roleNames.add(rt.roleName);
        }
        String primaryRoleCode = roleCodes.isEmpty() ? row.roleCode : roleCodes.get(0);
        String primaryRoleName = roleNames.isEmpty() ? row.roleName : roleNames.get(0);
        if (roleCodes.isEmpty() && row.roleCode != null && !row.roleCode.isBlank()) {
            roleCodes = List.of(row.roleCode);
            roleNames = List.of(row.roleName != null ? row.roleName : row.roleCode);
        }

        List<String> menus;
        List<String> datasources;
        List<String> kbIds;
        List<String> actions;
        String rowScopeMode;
        boolean sodReadonly;

        if (row.inheritRolePolicy && !boundRoles.isEmpty()) {
            LinkedHashSet<String> menuSet = new LinkedHashSet<>();
            LinkedHashSet<String> dsSet = new LinkedHashSet<>();
            LinkedHashSet<String> kbSet = new LinkedHashSet<>();
            LinkedHashSet<String> actSet = new LinkedHashSet<>();
            String bestScope = "OWNER_ONLY";
            int bestPriority = 0;
            boolean anySod = false;
            boolean hasAdminRole = false;

            for (RoleTemplate rt : boundRoles) {
                menuSet.addAll(rt.defaultMenus);
                dsSet.addAll(rt.defaultDatasources);
                kbSet.addAll(rt.defaultKbIds);
                actSet.addAll(rt.defaultActions);
                int p = ROW_SCOPE_PRIORITY.getOrDefault(rt.defaultRowScopeMode, 2);
                if (p > bestPriority) {
                    bestPriority = p;
                    bestScope = rt.defaultRowScopeMode;
                }
                if (rt.sodReadonly) {
                    anySod = true;
                }
                if ("ADMIN".equalsIgnoreCase(rt.roleCategory) || rt.defaultActions.contains("ALL")) {
                    hasAdminRole = true;
                }
            }
            menus = new ArrayList<>(menuSet);
            datasources = dsSet.contains("ALL") ? List.of("ALL") : new ArrayList<>(dsSet);
            kbIds = kbSet.contains("ALL") ? List.of("ALL") : new ArrayList<>(kbSet);
            actions = actSet.contains("ALL") ? List.of("ALL") : new ArrayList<>(actSet);
            rowScopeMode = bestScope;
            sodReadonly = !hasAdminRole && anySod;
        } else {
            menus = row.policyMenus;
            datasources = row.policyDatasources;
            kbIds = row.policyKbIds;
            actions = row.policyActions;
            rowScopeMode = row.policyRowScopeMode != null ? row.policyRowScopeMode : "DEPOT";
            sodReadonly = row.policySodReadonly;
        }

        List<String> effectiveDepots = resolveEffectiveDepots(row, rowScopeMode, allDepts);

        return UserContext.builder()
                .userCode(row.userCode)
                .username(row.username != null ? row.username : row.userCode.toLowerCase(Locale.ROOT))
                .displayName(row.displayName)
                .roleCode(primaryRoleCode)
                .roleName(primaryRoleName)
                .roleCodes(roleCodes)
                .roleNames(roleNames)
                .groupName(row.groupName)
                .companyName(row.companyName)
                .deptCode(row.deptCode != null && !row.deptCode.isBlank() ? row.deptCode : row.depotId)
                .depotId(row.depotId)
                .depotName(row.depotName)
                .jobTitle(row.jobTitle)
                .phone(row.phone)
                .email(row.email)
                .avatarBadge(row.avatarBadge)
                .mustChangePassword(row.mustChangePassword)
                .demoPreset(row.demoPreset)
                .allowedMenus(menus)
                .allowedDatasources(datasources)
                .allowedDepotIds(effectiveDepots)
                .rowScopeMode(rowScopeMode)
                .allowedKbIds(kbIds)
                .allowedActions(actions)
                .sodReadonly(sodReadonly)
                .build();
    }

    /**
     * 展开用户授权的部门/场站范围：
     * 1. 若含 ALL 或行级模式为 ALL，直接返回 ["ALL"]；
     * 2. 若授权了某个上级部门（如 COMP_BUS_1），自动向下展开该部门全部启用下级节点（如 DEPOT_WEST、DEPOT_EAST）；
     * 3. 自动合入未过期的临时跨区授权（temp_grants）。
     */
    private List<String> resolveEffectiveDepots(RawUserPolicy row, String rowScopeMode, List<DeptNode> allDepts) {
        if ("ALL".equalsIgnoreCase(rowScopeMode) || row.policyDepotIds.contains("ALL")) {
            return List.of("ALL");
        }
        LinkedHashSet<String> rawCodes = new LinkedHashSet<>(row.policyDepotIds);
        if (rawCodes.isEmpty() && row.depotId != null && !row.depotId.isBlank()) {
            rawCodes.add(row.depotId);
        }

        // 合入未过期的临时跨区授权
        Instant now = Instant.now();
        for (Map<String, Object> grant : row.tempGrants) {
            Object depotObj = grant.get("depotId");
            if (depotObj == null) {
                depotObj = grant.get("deptCode");
            }
            if (depotObj == null || String.valueOf(depotObj).isBlank()) {
                continue;
            }
            Object expObj = grant.get("expiresAt");
            if (expObj != null && !String.valueOf(expObj).isBlank()) {
                try {
                    if (Instant.parse(String.valueOf(expObj)).isBefore(now)) {
                        continue;
                    }
                } catch (Exception ignored) {
                    // 非标准 ISO 时间跳过过期拦截，容错处理
                }
            }
            rawCodes.add(String.valueOf(depotObj).trim());
        }

        if (rawCodes.contains("ALL")) {
            return List.of("ALL");
        }

        LinkedHashSet<String> expanded = new LinkedHashSet<>(rawCodes);
        for (String grantedCode : rawCodes) {
            for (DeptNode dept : allDepts) {
                if (dept.isDescendantOf(grantedCode)) {
                    expanded.add(dept.deptCode);
                }
            }
        }
        return new ArrayList<>(expanded);
    }

    private List<RoleTemplate> loadActiveRolesForUser(String userCode) {
        return jdbcTemplate.query(
                """
                SELECT r.role_code, r.role_name, r.role_category,
                       r.default_menus::text AS default_menus,
                       r.default_datasources::text AS default_datasources,
                       r.default_row_scope_mode,
                       r.default_kb_ids::text AS default_kb_ids,
                       r.default_actions::text AS default_actions,
                       r.sod_readonly
                FROM sys_user_role ur
                JOIN sys_role r ON ur.role_code = r.role_code
                WHERE ur.user_code = ? AND r.status = 'ACTIVE'
                ORDER BY ur.is_primary DESC, r.id ASC
                """,
                this::mapRoleRow,
                userCode
        );
    }

    private Map<String, List<RoleTemplate>> loadActiveRolesByUsers() {
        Map<String, List<RoleTemplate>> map = new HashMap<>();
        jdbcTemplate.query(
                """
                SELECT ur.user_code, r.role_code, r.role_name, r.role_category,
                       r.default_menus::text AS default_menus,
                       r.default_datasources::text AS default_datasources,
                       r.default_row_scope_mode,
                       r.default_kb_ids::text AS default_kb_ids,
                       r.default_actions::text AS default_actions,
                       r.sod_readonly
                FROM sys_user_role ur
                JOIN sys_role r ON ur.role_code = r.role_code
                WHERE r.status = 'ACTIVE'
                ORDER BY ur.is_primary DESC, r.id ASC
                """,
                rs -> {
                    String userCode = rs.getString("user_code");
                    map.computeIfAbsent(userCode, k -> new ArrayList<>()).add(mapRoleRow(rs, 0));
                }
        );
        return map;
    }

    private List<DeptNode> loadActiveDepartments() {
        return jdbcTemplate.query(
                "SELECT dept_code, parent_code, ancestors FROM sys_department WHERE status = 'ACTIVE'",
                (rs, rowNum) -> new DeptNode(
                        rs.getString("dept_code"),
                        rs.getString("parent_code"),
                        rs.getString("ancestors") != null ? rs.getString("ancestors") : ""
                )
        );
    }

    private RoleTemplate mapRoleRow(ResultSet rs, int rowNum) throws SQLException {
        return new RoleTemplate(
                rs.getString("role_code"),
                rs.getString("role_name"),
                rs.getString("role_category"),
                parseStringList(rs.getString("default_menus")),
                parseStringList(rs.getString("default_datasources")),
                rs.getString("default_row_scope_mode"),
                parseStringList(rs.getString("default_kb_ids")),
                parseStringList(rs.getString("default_actions")),
                rs.getBoolean("sod_readonly")
        );
    }

    private RawUserPolicy mapRawRow(ResultSet rs, int rowNum) throws SQLException {
        Boolean inheritObj = (Boolean) rs.getObject("inherit_role_policy");
        return new RawUserPolicy(
                rs.getString("user_code"),
                rs.getString("username"),
                rs.getString("display_name"),
                rs.getString("role_code"),
                rs.getString("role_name"),
                rs.getString("group_name"),
                rs.getString("company_name"),
                rs.getString("dept_code"),
                rs.getString("depot_id"),
                rs.getString("depot_name"),
                rs.getString("job_title"),
                rs.getString("phone") != null ? rs.getString("phone") : "",
                rs.getString("email") != null ? rs.getString("email") : "",
                rs.getString("avatar_badge"),
                rs.getBoolean("must_change_password"),
                rs.getBoolean("is_demo_preset"),
                inheritObj == null || inheritObj,
                parseStringList(rs.getString("allowed_menus")),
                parseStringList(rs.getString("allowed_datasources")),
                parseStringList(rs.getString("allowed_depot_ids")),
                rs.getString("row_scope_mode"),
                parseStringList(rs.getString("allowed_kb_ids")),
                parseStringList(rs.getString("allowed_actions")),
                rs.getBoolean("sod_readonly"),
                parseMapList(rs.getString("temp_grants"))
        );
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private List<Map<String, Object>> parseMapList(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AuthCredentialRecord {
        private String userCode;
        private String username;
        private String displayName;
        private String passwordHash;
        private String status;
        private int loginFailCount;
        private Instant lockedUntil;
        private boolean demoPreset;
        private boolean mustChangePassword;
    }

    private record RoleTemplate(
            String roleCode,
            String roleName,
            String roleCategory,
            List<String> defaultMenus,
            List<String> defaultDatasources,
            String defaultRowScopeMode,
            List<String> defaultKbIds,
            List<String> defaultActions,
            boolean sodReadonly
    ) {}

    private record DeptNode(String deptCode, String parentCode, String ancestors) {
        boolean isDescendantOf(String ancestorCode) {
            if (ancestorCode == null || ancestorCode.isBlank() || ancestors == null || ancestors.isBlank()) {
                return false;
            }
            for (String part : ancestors.split(",")) {
                if (ancestorCode.equals(part.trim())) {
                    return true;
                }
            }
            return false;
        }
    }

    private record RawUserPolicy(
            String userCode,
            String username,
            String displayName,
            String roleCode,
            String roleName,
            String groupName,
            String companyName,
            String deptCode,
            String depotId,
            String depotName,
            String jobTitle,
            String phone,
            String email,
            String avatarBadge,
            boolean mustChangePassword,
            boolean demoPreset,
            boolean inheritRolePolicy,
            List<String> policyMenus,
            List<String> policyDatasources,
            List<String> policyDepotIds,
            String policyRowScopeMode,
            List<String> policyKbIds,
            List<String> policyActions,
            boolean policySodReadonly,
            List<Map<String, Object>> tempGrants
    ) {}
}
