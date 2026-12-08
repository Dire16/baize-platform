package com.baize.audit;

import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 全链路不可篡改审计账本服务。
 * 负责记录所有越权拦截红牌事件、查数溯源与 Action 执行凭证。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public String recordIntercept(
            UserContext ctx,
            String denyCode,
            String targetResource,
            String detailMessage,
            Map<String, Object> snapshot) {
        String traceId = "TRC-DENY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        insertLog(traceId, "PERM_INTERCEPT", "DENIED", denyCode, ctx, targetResource, detailMessage, List.of(), snapshot);
        return traceId;
    }

    public String recordAllowed(
            UserContext ctx,
            String eventType,
            String targetResource,
            String detailMessage,
            List<String> citedRules,
            Map<String, Object> snapshot) {
        String traceId = "TRC-OK-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        insertLog(traceId, eventType, "ALLOWED", null, ctx, targetResource, detailMessage, citedRules, snapshot);
        return traceId;
    }

    private void insertLog(
            String traceId,
            String eventType,
            String decisionResult,
            String denyCode,
            UserContext ctx,
            String targetResource,
            String detailMessage,
            List<String> citedRules,
            Map<String, Object> snapshot) {
        try {
            String rulesJson = objectMapper.writeValueAsString(citedRules != null ? citedRules : List.of());
            String snapJson = objectMapper.writeValueAsString(snapshot != null ? snapshot : Map.of());
            jdbcTemplate.update(
                    """
                    INSERT INTO audit_event_log (
                        trace_id, event_type, decision_result, deny_code,
                        operator_code, operator_name, operator_role, depot_id,
                        target_resource, detail_message, cited_rule_codes, snapshot_payload
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb)
                    """,
                    traceId,
                    eventType,
                    decisionResult,
                    denyCode,
                    ctx != null ? ctx.getUserCode() : "ANONYMOUS",
                    ctx != null ? ctx.getDisplayName() : "未认证访客",
                    ctx != null ? ctx.getRoleCode() : "NONE",
                    ctx != null ? ctx.getDepotId() : null,
                    targetResource,
                    detailMessage,
                    rulesJson,
                    snapJson
            );
        } catch (Exception e) {
            log.error("[AuditLogService] Failed to persist audit log traceId={}", traceId, e);
        }
    }

    public List<Map<String, Object>> listRecentLogs(int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 100);
        return jdbcTemplate.query(
                """
                SELECT id, trace_id, event_type, decision_result, deny_code,
                       operator_code, operator_name, operator_role, depot_id,
                       target_resource, detail_message, cited_rule_codes::text AS cited_rule_codes,
                       created_at
                FROM audit_event_log
                ORDER BY created_at DESC, id DESC
                LIMIT ?
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("traceId", rs.getString("trace_id"));
                    row.put("eventType", rs.getString("event_type"));
                    row.put("decisionResult", rs.getString("decision_result"));
                    row.put("denyCode", rs.getString("deny_code"));
                    row.put("operatorCode", rs.getString("operator_code"));
                    row.put("operatorName", rs.getString("operator_name"));
                    row.put("operatorRole", rs.getString("operator_role"));
                    row.put("depotId", rs.getString("depot_id"));
                    row.put("targetResource", rs.getString("target_resource"));
                    row.put("detailMessage", rs.getString("detail_message"));
                    row.put("citedRuleCodes", rs.getString("cited_rule_codes"));
                    OffsetDateTime createdAt = rs.getObject("created_at", OffsetDateTime.class);
                    row.put("createdAt", createdAt != null ? createdAt.toString() : null);
                    return row;
                },
                safeLimit
        );
    }
}
