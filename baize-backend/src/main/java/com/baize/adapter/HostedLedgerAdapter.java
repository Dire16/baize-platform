package com.baize.adapter;

import com.baize.common.BizException;
import com.baize.common.ErrorCode;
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
 * 内置轻托管适配器：真实读写 PostgreSQL 的 onto_object_instance (JSONB)，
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
        String requestedDepotId = filters != null && filters.get("depotId") != null ? String.valueOf(filters.get("depotId")) : null;
        if (requestedDepotId != null && !requestedDepotId.isBlank()) {
            permissionGuard.assertDepotAccess(ctx, requestedDepotId);
        }

        Map<String, Object> roleViewConfig = loadRoleViewConfig(objectType);
        StringBuilder sql = new StringBuilder("""
                SELECT instance_code, object_type_code, industry_domain, title, status, severity,
                       depot_id, depot_name, owner_id, source_mode, external_ref_no, properties::text AS props
                FROM onto_object_instance
                WHERE NOT (object_type_code='Incident' AND status='DEMO_RESET')
                """);
        List<Object> args = new ArrayList<>();

        if (objectType != null && !objectType.isBlank()) {
            sql.append(" AND object_type_code = ?");
            args.add(objectType);
        }

        if (filters != null && filters.get("industryDomain") != null && !String.valueOf(filters.get("industryDomain")).isBlank()) {
            sql.append(" AND industry_domain = ?");
            args.add(String.valueOf(filters.get("industryDomain")));
        }

        // The inbox refresh must not load or project the entire closed-event archive.
        if ("Incident".equals(objectType) && filters!=null && Boolean.TRUE.equals(filters.get("openIncidentsOnly"))) {
            sql.append(" AND status IN ('OPEN','DISPATCHING','IN_PROGRESS')");
        }

        if (filters != null && filters.get("status") != null && !String.valueOf(filters.get("status")).isBlank()) {
            sql.append(" AND status = ?");
            args.add(String.valueOf(filters.get("status")));
        }

        if (requestedDepotId != null && !requestedDepotId.isBlank()) {
            sql.append(" AND depot_id = ?");
            args.add(requestedDepotId);
        } else if (!ctx.hasAllScope(ctx.getAllowedDepotIds())) {
            List<String> allowedDepots = ctx.getAllowedDepotIds();
            if (allowedDepots.isEmpty()) {
                return Collections.emptyList();
            }
            String placeholders = String.join(",", Collections.nCopies(allowedDepots.size(), "?"));
            sql.append(" AND depot_id IN (").append(placeholders).append(")");
            args.addAll(allowedDepots);
        }

        if (("OWNER_ONLY".equalsIgnoreCase(ctx.getRowScopeMode()) && "Incident".equalsIgnoreCase(objectType))
                || "LeaveRequest".equalsIgnoreCase(objectType)) {
            sql.append(" AND owner_id = ?");
            args.add(ctx.getUserCode());
        }

        sql.append(" ORDER BY id DESC");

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

    public OntoObjectRecord findByCode(String instanceCode, UserContext ctx, boolean applyProjection) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                """
                SELECT instance_code, object_type_code, industry_domain, title, status, severity,
                       depot_id, depot_name, owner_id, source_mode, external_ref_no, properties::text AS props
                FROM onto_object_instance
                WHERE instance_code = ?
                """,
                instanceCode
        );
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到本体实例: " + instanceCode);
        }
        Map<String, Object> r = rows.get(0);
        String depotId = String.valueOf(r.get("depot_id"));
        if (ctx != null) {
            permissionGuard.assertDepotAccess(ctx, depotId);
        }
        String objectType = String.valueOf(r.get("object_type_code"));
        if (ctx != null && (("OWNER_ONLY".equalsIgnoreCase(ctx.getRowScopeMode()) && "Incident".equals(objectType))
                || "LeaveRequest".equals(objectType)) && !ctx.getUserCode().equals(r.get("owner_id"))) {
            throw new BizException(ErrorCode.NOT_FOUND, "当前范围内未找到该记录");
        }
        Map<String, Object> rawProps = parseMap((String) r.get("props"));
        Map<String, Object> roleViewConfig = loadRoleViewConfig(objectType);
        Map<String, Object> props = (applyProjection && ctx != null)
                ? viewProjectionService.projectProperties(rawProps, roleViewConfig, ctx)
                : rawProps;
        List<String> actions = ctx != null
                ? viewProjectionService.resolveAuthorizedActions(roleViewConfig, ctx)
                : List.of();

        return OntoObjectRecord.builder()
                .instanceCode(String.valueOf(r.get("instance_code")))
                .objectTypeCode(objectType)
                .industryDomain(String.valueOf(r.get("industry_domain")))
                .title(String.valueOf(r.get("title")))
                .status(String.valueOf(r.get("status")))
                .severity(String.valueOf(r.get("severity")))
                .depotId(depotId)
                .depotName(String.valueOf(r.get("depot_name")))
                .ownerId(r.get("owner_id") != null ? String.valueOf(r.get("owner_id")) : null)
                .sourceMode(String.valueOf(r.get("source_mode")))
                .externalRefNo(r.get("external_ref_no") != null ? String.valueOf(r.get("external_ref_no")) : null)
                .properties(props)
                .authorizedActions(actions)
                .build();
    }

    public OntoObjectRecord createInstance(
            String instanceCode,
            String objectTypeCode,
            String industryDomain,
            String title,
            String status,
            String severity,
            String depotId,
            String depotName,
            String ownerId,
            String sourceMode,
            String externalRefNo,
            Map<String, Object> properties,
            UserContext ctx) {
        if (ctx != null) {
            permissionGuard.assertDepotAccess(ctx, depotId);
        }
        String code = (instanceCode == null || instanceCode.isBlank())
                ? generateCode(objectTypeCode)
                : instanceCode.trim();
        String propsJson = toJson(properties != null ? properties : Map.of());
        jdbcTemplate.update(
                """
                INSERT INTO onto_object_instance (
                    instance_code, object_type_code, industry_domain, title, status, severity,
                    depot_id, depot_name, owner_id, source_mode, external_ref_no, properties
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                """,
                code,
                objectTypeCode,
                industryDomain != null && !industryDomain.isBlank() ? industryDomain : "TRANSIT",
                title,
                status != null && !status.isBlank() ? status : "OPEN",
                severity != null && !severity.isBlank() ? severity : "MEDIUM",
                depotId,
                depotName != null && !depotName.isBlank() ? depotName : depotId,
                ownerId,
                sourceMode != null && !sourceMode.isBlank() ? sourceMode : adapterMode(),
                externalRefNo,
                propsJson
        );
        return findByCode(code, ctx, true);
    }

    public OntoObjectRecord updateInstance(
            String instanceCode,
            String title,
            String status,
            String severity,
            String ownerId,
            String externalRefNo,
            Map<String, Object> propertiesPatch,
            UserContext ctx) {
        OntoObjectRecord existing = findByCode(instanceCode, ctx, false);
        Map<String, Object> mergedProps = new LinkedHashMap<>(existing.getProperties() != null ? existing.getProperties() : Map.of());
        if (propertiesPatch != null) {
            mergedProps.putAll(propertiesPatch);
        }
        jdbcTemplate.update(
                """
                UPDATE onto_object_instance
                SET title = COALESCE(?, title),
                    status = COALESCE(?, status),
                    severity = COALESCE(?, severity),
                    owner_id = COALESCE(?, owner_id),
                    external_ref_no = COALESCE(?, external_ref_no),
                    properties = ?::jsonb,
                    updated_at = NOW()
                WHERE instance_code = ?
                """,
                blankToNull(title),
                blankToNull(status),
                blankToNull(severity),
                blankToNull(ownerId),
                blankToNull(externalRefNo),
                toJson(mergedProps),
                instanceCode
        );
        return findByCode(instanceCode, ctx, true);
    }

    @Override
    public Map<String, Object> executeWrite(String actionCode, Map<String, Object> formData, UserContext ctx) {
        Map<String, Object> data = formData != null ? formData : Map.of();
        String receiptNo = "BZ-HOSTED-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String targetCode = data.get("instanceCode") != null ? String.valueOf(data.get("instanceCode"))
                : (data.get("incidentCode") != null ? String.valueOf(data.get("incidentCode")) : null);

        if (targetCode != null && !targetCode.isBlank()) {
            String newStatus = data.get("status") != null ? String.valueOf(data.get("status")) : null;
            String newOwner = data.get("assigneeCode") != null ? String.valueOf(data.get("assigneeCode")) : null;
            updateInstance(targetCode, null, newStatus, null, newOwner, receiptNo, data, ctx);
        }

        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("adapterMode", adapterMode());
        receipt.put("actionCode", actionCode);
        receipt.put("receiptNo", receiptNo);
        receipt.put("instanceCode", targetCode);
        receipt.put("status", "PERSISTED");
        return receipt;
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
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String blankToNull(String val) {
        return (val == null || val.isBlank()) ? null : val;
    }

    private String generateCode(String objectTypeCode) {
        String prefix = switch (objectTypeCode != null ? objectTypeCode : "OBJ") {
            case "Incident" -> "INC";
            case "Asset" -> "AST";
            case "LeaveRequest" -> "OA";
            default -> "OBJ";
        };
        return prefix + "-2026-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }
}
