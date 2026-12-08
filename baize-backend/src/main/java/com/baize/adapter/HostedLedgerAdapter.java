package com.baize.adapter;

import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.ViewProjectionService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 内置轻托管适配器：读写 PostgreSQL 的 onto_object_instance (JSONB)，
 * 强制在后端执行 行级 ABAC 过滤 + 列级视图投影 + Action 按钮绑定。
 */
@Component
@RequiredArgsConstructor
public class HostedLedgerAdapter implements DataSourceAdapter {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final FourDimPermissionGuard permissionGuard;
    private final ViewProjectionService viewProjectionService;

    @Override
    public String adapterMode() {
        return "HOSTED_LEDGER";
    }

    @Override
    public List<OntoObjectRecord> query(String objectType, Map<String, Object> filters, UserContext ctx) {
        String requestedDepotId = filters != null ? (String) filters.get("depotId") : null;
        if (requestedDepotId != null && !requestedDepotId.isBlank()) {
            // 显式请求跨场站数据时，后端直接硬拦截并写入审计账本
            permissionGuard.assertDepotAccess(ctx, requestedDepotId);
        }

        Map<String, Object> roleViewConfig = loadRoleViewConfig(objectType);
        StringBuilder sql = new StringBuilder("""
                SELECT instance_code, object_type_code, industry_domain, title, status, severity,
                       depot_id, depot_name, owner_id, source_mode, external_ref_no, properties::text AS props
                FROM onto_object_instance
                WHERE 1=1
                """);
        List<Object> args = new ArrayList<>();

        if (objectType != null && !objectType.isBlank()) {
            sql.append(" AND object_type_code = ?");
            args.add(objectType);
        }

        if (requestedDepotId != null && !requestedDepotId.isBlank()) {
            sql.append(" AND depot_id = ?");
            args.add(requestedDepotId);
        } else if (!ctx.hasAllScope(ctx.getAllowedDepotIds())) {
            // 行级 ABAC SQL 硬隔离
            List<String> allowedDepots = ctx.getAllowedDepotIds();
            if (allowedDepots.isEmpty()) {
                return Collections.emptyList();
            }
            String placeholders = String.join(",", Collections.nCopies(allowedDepots.size(), "?"));
            sql.append(" AND depot_id IN (").append(placeholders).append(")");
            args.addAll(allowedDepots);
        }

        // 维修员行级模式：仅可见分派给本人的工单
        if ("OWNER_ONLY".equalsIgnoreCase(ctx.getRowScopeMode()) && "Incident".equalsIgnoreCase(objectType)) {
            sql.append(" AND owner_id = ?");
            args.add(ctx.getUserCode());
        }

        sql.append(" ORDER BY id ASC");

        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> {
            Map<String, Object> rawProps = parseMap(rs.getString("props"));
            Map<String, Object> projectedProps = viewProjectionService.projectProperties(rawProps, roleViewConfig, ctx);
            List<String> authorizedActions = viewProjectionService.resolveAuthorizedActions(roleViewConfig, ctx);
            return OntoObjectRecord.builder()
                    .instanceCode(rs.getString("instance_code"))
                    .objectTypeCode(rs.getString("object_type_code"))
                    .industryDomain(rs.getString("industry_domain"))
                    .title(rs.getString("title"))
                    .status(rs.getString("status"))
                    .severity(rs.getString("severity"))
                    .depotId(rs.getString("depot_id"))
                    .depotName(rs.getString("depot_name"))
                    .ownerId(rs.getString("owner_id"))
                    .sourceMode(rs.getString("source_mode"))
                    .externalRefNo(rs.getString("external_ref_no"))
                    .properties(projectedProps)
                    .authorizedActions(authorizedActions)
                    .build();
        }, args.toArray());
    }

    @Override
    public Map<String, Object> executeWrite(String actionCode, Map<String, Object> formData, UserContext ctx) {
        return Map.of(
                "adapterMode", adapterMode(),
                "actionCode", actionCode,
                "receiptNo", "BZ-HOSTED-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(),
                "status", "ACCEPTED_WEEK1_SKELETON"
        );
    }

    private Map<String, Object> loadRoleViewConfig(String objectType) {
        if (objectType == null || objectType.isBlank()) {
            return Collections.emptyMap();
        }
        List<String> configs = jdbcTemplate.query(
                "SELECT role_view_config::text FROM onto_object_type WHERE type_code = ?",
                (rs, rowNum) -> rs.getString(1),
                objectType
        );
        return configs.isEmpty() ? Collections.emptyMap() : parseMap(configs.get(0));
    }

    private Map<String, Object> parseMap(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }
}
