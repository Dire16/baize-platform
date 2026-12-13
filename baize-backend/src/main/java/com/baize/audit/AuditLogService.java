package com.baize.audit;

import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 审计账本追加服务。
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
        String traceId = "TRC-DENY-" + UUID.randomUUID().toString().toUpperCase(java.util.Locale.ROOT);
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
        String traceId = "TRC-OK-" + UUID.randomUUID().toString().toUpperCase(java.util.Locale.ROOT);
        insertLog(traceId, eventType, "ALLOWED", null, ctx, targetResource, detailMessage, citedRules, snapshot);
        return traceId;
    }

    public void loginDenied(UserContext ctx, String reason) {
        insertLog("TRC-AUTH-"+UUID.randomUUID(), "AUTH_FAILURE", "DENIED", reason,
                ctx, "AUTH:LOGIN", switch(reason) {
                    case "ACCOUNT_LOCKED" -> "账号锁定，登录被拒绝";
                    case "ACCOUNT_DISABLED" -> "停用账号尝试登录";
                    default -> "账号或密码校验失败";
                }, List.of(), Map.of());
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
            var evidence = new LinkedHashMap<String,Object>();
            if (snapshot != null) evidence.putAll(snapshot);
            if (ctx != null) {
                evidence.put("_roleCodes", ctx.getRoleCodes());
                evidence.put("_deptName", ctx.getDepotName());
            }
            String snapJson = objectMapper.writeValueAsString(evidence);
            jdbcTemplate.update(
                    """
                    INSERT INTO audit_event_log (
                        trace_id, event_type, decision_result, deny_code,
                        operator_code, operator_name, operator_role, depot_id,
                        target_resource, detail_message, cited_rule_codes, snapshot_payload, diff_payload
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb)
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
                    snapJson,
                    objectMapper.writeValueAsString(evidence.getOrDefault("changes",Map.of()))
            );
        } catch (Exception e) {
            log.error("[AuditLogService] Failed to persist audit log traceId={}", traceId);
            throw new com.baize.common.BizException(com.baize.common.ErrorCode.INTERNAL_ERROR,"审计记录写入失败，请核实操作结果");
        }
    }
}
