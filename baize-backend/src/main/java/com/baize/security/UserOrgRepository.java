package com.baize.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class UserOrgRepository {

    private static final String BASE_SELECT = """
            SELECT u.user_code, u.display_name, u.role_code, u.role_name,
                   u.group_name, u.company_name, u.depot_id, u.depot_name,
                   u.job_title, u.avatar_badge,
                   p.allowed_menus::text AS allowed_menus,
                   p.allowed_datasources::text AS allowed_datasources,
                   p.allowed_depot_ids::text AS allowed_depot_ids,
                   p.row_scope_mode,
                   p.allowed_kb_ids::text AS allowed_kb_ids,
                   p.allowed_actions::text AS allowed_actions,
                   p.sod_readonly
            FROM sys_user_org u
            JOIN sys_perm_policy p ON u.user_code = p.user_code
            WHERE u.status = 'ACTIVE'
            """;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public List<UserContext> findAllActiveUsers() {
        return jdbcTemplate.query(BASE_SELECT + " ORDER BY u.id ASC", this::mapRow);
    }

    public Optional<UserContext> findByUserCode(String userCode) {
        List<UserContext> list = jdbcTemplate.query(
                BASE_SELECT + " AND u.user_code = ?",
                this::mapRow,
                userCode
        );
        return list.stream().findFirst();
    }

    private UserContext mapRow(ResultSet rs, int rowNum) throws SQLException {
        return UserContext.builder()
                .userCode(rs.getString("user_code"))
                .displayName(rs.getString("display_name"))
                .roleCode(rs.getString("role_code"))
                .roleName(rs.getString("role_name"))
                .groupName(rs.getString("group_name"))
                .companyName(rs.getString("company_name"))
                .depotId(rs.getString("depot_id"))
                .depotName(rs.getString("depot_name"))
                .jobTitle(rs.getString("job_title"))
                .avatarBadge(rs.getString("avatar_badge"))
                .allowedMenus(parseStringList(rs.getString("allowed_menus")))
                .allowedDatasources(parseStringList(rs.getString("allowed_datasources")))
                .allowedDepotIds(parseStringList(rs.getString("allowed_depot_ids")))
                .rowScopeMode(rs.getString("row_scope_mode"))
                .allowedKbIds(parseStringList(rs.getString("allowed_kb_ids")))
                .allowedActions(parseStringList(rs.getString("allowed_actions")))
                .sodReadonly(rs.getBoolean("sod_readonly"))
                .build();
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
}
