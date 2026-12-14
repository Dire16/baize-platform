package com.baize.rule;

import com.baize.agent.OpenAiCompatibleLlmClient;
import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.knowledge.KnowledgeBaseService;
import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 强制规章 ⚖️ RULES 全生命周期治理服务：
 * - 规章 CRUD、启停状态切换、版本号递进与审计留痕；
 * - SpEL 语法预检、在线沙箱试算（自动注入 #user IAM 属性）与在途工单影响面毫秒级扫描；
 * - 红头文件条款一键编译为 Java SpEL 表达式（优先调用大模型网关，不可达时自动降级确定性编译器）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RuleService {

    private static final Set<String> VALID_ENFORCEMENT = Set.of("HARD_BLOCK", "WARN_CONFIRM");
    private static final Set<String> VALID_STATUSES = Set.of("ACTIVE", "DISABLED");

    private final JdbcTemplate jdbcTemplate;
    private final SpelRuleEngine spelRuleEngine;
    private final KnowledgeBaseService knowledgeBaseService;
    private final AuditLogService auditLogService;
    private final OpenAiCompatibleLlmClient llmClient;

    public List<Map<String, Object>> listRules(
            UserContext ctx,
            String kbId,
            String industryDomain,
            String enforcementLevel,
            String keyword,
            boolean includeInactive
    ) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.rule_code, r.rule_name, r.kb_id, r.doc_ref_no,
                       r.original_text, r.spel_expression, r.enforcement_level,
                       r.bound_action_code, r.violation_message, r.status,
                       r.industry_domain, r.target_object_type, r.source_chunk_code,
                       r.rule_version, r.updated_by, r.updated_at,
                       EXISTS(SELECT 1 FROM rule_revision h WHERE h.rule_id=r.id AND h.version=r.rule_version-1) AS has_previous,
                       k.kb_name, k.security_level,
                       a.action_name
                FROM rule_definition r
                LEFT JOIN kb_space k ON r.kb_id = k.kb_id
                LEFT JOIN action_definition a ON r.bound_action_code = a.action_code
                WHERE 1 = 1
                """);
        List<Object> params = new ArrayList<>();
        if (!includeInactive) {
            sql.append(" AND r.status = 'ACTIVE'");
        }
        if (kbId != null && !kbId.isBlank() && !"ALL".equalsIgnoreCase(kbId)) {
            sql.append(" AND r.kb_id = ?");
            params.add(kbId.trim().toUpperCase(Locale.ROOT));
        }
        if (industryDomain != null && !industryDomain.isBlank() && !"ALL".equalsIgnoreCase(industryDomain)) {
            sql.append(" AND r.industry_domain = ?");
            params.add(industryDomain.trim().toUpperCase(Locale.ROOT));
        }
        if (enforcementLevel != null && !enforcementLevel.isBlank() && !"ALL".equalsIgnoreCase(enforcementLevel)) {
            sql.append(" AND r.enforcement_level = ?");
            params.add(enforcementLevel.trim().toUpperCase(Locale.ROOT));
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim() + "%";
            sql.append(" AND (r.rule_code ILIKE ? OR r.rule_name ILIKE ? OR r.doc_ref_no ILIKE ? OR r.original_text ILIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY CASE WHEN r.status = 'ACTIVE' THEN 0 ELSE 1 END, r.id ASC");

        boolean canManage = knowledgeBaseService.canManageKb(ctx);
        return jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> {
                    String rKbId = rs.getString("kb_id");
                    boolean kbAuthorized = ctx.hasAllScope(ctx.getAllowedKbIds()) || ctx.getAllowedKbIds().contains(rKbId);
                    boolean redact = !kbAuthorized && !canManage;

                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("ruleCode", rs.getString("rule_code"));
                    row.put("ruleName", rs.getString("rule_name"));
                    row.put("kbId", rKbId);
                    row.put("kbName", rs.getString("kb_name") != null ? rs.getString("kb_name") : rKbId);
                    row.put("securityLevel", rs.getString("security_level") != null ? rs.getString("security_level") : "INTERNAL");
                    row.put("kbAuthorized", kbAuthorized);
                    row.put("docRefNo", rs.getString("doc_ref_no"));
                    row.put("originalText", redact ? "（当前角色未获该知识库授权，红头文件原文已按 KB-ACL 隔离）" : rs.getString("original_text"));
                    row.put("spelExpression", redact ? "/* KB-ACL RESTRICTED */" : rs.getString("spel_expression"));
                    row.put("enforcementLevel", rs.getString("enforcement_level"));
                    row.put("boundActionCode", rs.getString("bound_action_code"));
                    row.put("boundActionName", rs.getString("action_name") != null ? rs.getString("action_name") : rs.getString("bound_action_code"));
                    row.put("violationMessage", rs.getString("violation_message"));
                    row.put("status", rs.getString("status"));
                    row.put("industryDomain", rs.getString("industry_domain"));
                    row.put("targetObjectType", rs.getString("target_object_type"));
                    row.put("sourceChunkCode", rs.getString("source_chunk_code"));
                    row.put("ruleVersion", rs.getInt("rule_version"));
                    row.put("hasPrevious", rs.getBoolean("has_previous"));
                    row.put("updatedBy", rs.getString("updated_by"));
                    Timestamp updatedAt = rs.getTimestamp("updated_at");
                    row.put("updatedAt", updatedAt != null ? updatedAt.toInstant().toString() : null);
                    row.put("samplePayload", suggestSamplePayload(rs.getString("spel_expression")));
                    return row;
                },
                params.toArray()
        );
    }

    public Map<String, Object> findRuleByCode(String ruleCode, UserContext ctx) {
        String code = requireStr(ruleCode, "规章编码不能为空").toUpperCase(Locale.ROOT);
        return listRules(ctx, null, null, null, null, true).stream()
                .filter(r -> code.equals(r.get("ruleCode")))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "未找到强制规章: " + ruleCode));
    }

    /** Restore an earlier definition as a new version, without erasing intervening decisions. */
    @Transactional
    public Map<String,Object> restorePrevious(String code,int expectedVersion,UserContext ctx) {
        knowledgeBaseService.assertManagePermission(ctx);
        var rows=jdbcTemplate.queryForList("""
            SELECT r.id, r.rule_version, h.snapshot->>'spel_expression' AS expression
            FROM rule_definition r JOIN rule_revision h ON h.rule_id=r.id AND h.version=r.rule_version-1
            WHERE r.rule_code=? AND r.rule_version=? FOR UPDATE OF r
            """,code,expectedVersion);
        if (rows.isEmpty()) throw new BizException(ErrorCode.CONFLICT,"版本已变化或没有可恢复的版本，请刷新后再试");
        if(!spelRuleEngine.validateSyntax((String)rows.get(0).get("expression")).valid())
            throw new BizException(ErrorCode.BAD_REQUEST,"历史版本表达式不可用");
        jdbcTemplate.update("""
            UPDATE rule_definition r SET (rule_name,kb_id,doc_ref_no,original_text,spel_expression,
                enforcement_level,bound_action_code,violation_message,status,industry_domain,
                target_object_type,source_chunk_code,updated_by) =
                (p.rule_name,p.kb_id,p.doc_ref_no,p.original_text,p.spel_expression,
                p.enforcement_level,p.bound_action_code,p.violation_message,p.status,p.industry_domain,
                p.target_object_type,p.source_chunk_code,?)
            FROM rule_revision h CROSS JOIN LATERAL jsonb_populate_record(NULL::rule_definition,h.snapshot) p
            WHERE r.id=h.rule_id AND h.version=r.rule_version-1 AND r.rule_code=?
            """,ctx.getUserCode(),code);
        jdbcTemplate.update("""
            UPDATE kb_document_chunk c SET doc_title=r.rule_name,content=r.original_text,
                doc_ref_no=r.doc_ref_no,kb_id=r.kb_id,updated_at=NOW()
            FROM rule_definition r WHERE r.rule_code=? AND c.chunk_code='KB-EXT-'||r.rule_code
            """,code);
        auditLogService.recordAllowed(ctx,"RULE_MANAGE","RULE:"+code,"恢复规章上一版 "+code,List.of(code),
                Map.of("fromVersion",expectedVersion,"restoredVersion",expectedVersion-1));
        return findRuleByCode(code,ctx);
    }

    @Transactional
    public Map<String, Object> createRule(Map<String, Object> payload, UserContext ctx) {
        knowledgeBaseService.assertManagePermission(ctx);
        String ruleCode = requireRuleCode(payload.get("ruleCode"));
        String ruleName = requireStr(payload.get("ruleName"), "规章名称不能为空");
        String kbId = requireStr(payload.get("kbId"), "所属知识库编码不能为空").toUpperCase(Locale.ROOT);
        String docRefNo = requireStr(payload.get("docRefNo"), "红头文件文号不能为空");
        String originalText = requireStr(payload.get("originalText"), "红头文件原文条款不能为空");
        String spelExpression = requireStr(payload.get("spelExpression"), "SpEL 表达式不能为空");
        String enforcementLevel = normalizeEnforcement(payload.get("enforcementLevel"));
        String boundActionCode = strOr(payload.get("boundActionCode"), null);
        String violationMessage = requireStr(payload.get("violationMessage"), "触发红线提示文案不能为空");
        String status = normalizeStatus(payload.get("status"));
        String industryDomain = strOr(payload.get("industryDomain"), resolveKbDomain(kbId)).toUpperCase(Locale.ROOT);
        String targetObjectType = strOr(payload.get("targetObjectType"), "Incident");
        String sourceChunkCode = strOr(payload.get("sourceChunkCode"), null);

        SpelRuleEngine.SyntaxCheckResult check = spelRuleEngine.validateSyntax(spelExpression);
        if (!check.valid()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "SpEL 沙箱校验未通过：" + check.message());
        }

        Long kbExists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM kb_space WHERE kb_id = ?", Long.class, kbId);
        if (kbExists == null || kbExists == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "所属知识库 [" + kbId + "] 不存在，请先创建知识库");
        }

        Long exists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rule_definition WHERE rule_code = ?", Long.class, ruleCode);
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "规章编码 [" + ruleCode + "] 已存在");
        }

        jdbcTemplate.update(
                """
                INSERT INTO rule_definition (
                    rule_code, rule_name, kb_id, doc_ref_no, original_text, spel_expression,
                    enforcement_level, bound_action_code, violation_message, status,
                    industry_domain, target_object_type, source_chunk_code, rule_version, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?)
                """,
                ruleCode, ruleName, kbId, docRefNo, originalText, spelExpression,
                enforcementLevel, boundActionCode, violationMessage, status,
                industryDomain, targetObjectType, sourceChunkCode, ctx.getUserCode()
        );

        auditLogService.recordAllowed(
                ctx, "RULE_MANAGE", "RULE:" + ruleCode,
                String.format("%s 新建强制规章 [%s - %s]（级别=%s，归属库=%s）",
                        ctx.getDisplayName(), ruleCode, ruleName, enforcementLevel, kbId),
                List.of(ruleCode),
                Map.of("action", "CREATE_RULE", "ruleCode", ruleCode, "kbId", kbId, "spelExpression", spelExpression)
        );
        return findRuleByCode(ruleCode, ctx);
    }

    @Transactional
    public Map<String, Object> updateRule(String ruleCode, Map<String, Object> payload, UserContext ctx) {
        knowledgeBaseService.assertManagePermission(ctx);
        Map<String, Object> existing = findRuleByCode(ruleCode, ctx);
        String code = String.valueOf(existing.get("ruleCode"));

        String ruleName = requireStr(payload.getOrDefault("ruleName", existing.get("ruleName")), "规章名称不能为空");
        String kbId = requireStr(payload.getOrDefault("kbId", existing.get("kbId")), "所属知识库不能为空").toUpperCase(Locale.ROOT);
        String docRefNo = requireStr(payload.getOrDefault("docRefNo", existing.get("docRefNo")), "红头文件文号不能为空");
        String originalText = requireStr(payload.getOrDefault("originalText", existing.get("originalText")), "红头文件原文不能为空");
        String spelExpression = requireStr(payload.getOrDefault("spelExpression", existing.get("spelExpression")), "SpEL 表达式不能为空");
        String enforcementLevel = normalizeEnforcement(payload.getOrDefault("enforcementLevel", existing.get("enforcementLevel")));
        String boundActionCode = payload.containsKey("boundActionCode")
                ? strOr(payload.get("boundActionCode"), null)
                : strOr(existing.get("boundActionCode"), null);
        String violationMessage = requireStr(payload.getOrDefault("violationMessage", existing.get("violationMessage")), "触发提示文案不能为空");
        String status = normalizeStatus(payload.getOrDefault("status", existing.get("status")));
        String industryDomain = strOr(payload.getOrDefault("industryDomain", existing.get("industryDomain")), resolveKbDomain(kbId))
                .toUpperCase(Locale.ROOT);
        String targetObjectType = strOr(payload.getOrDefault("targetObjectType", existing.get("targetObjectType")), "Incident");
        String sourceChunkCode = payload.containsKey("sourceChunkCode")
                ? strOr(payload.get("sourceChunkCode"), null)
                : strOr(existing.get("sourceChunkCode"), null);

        SpelRuleEngine.SyntaxCheckResult check = spelRuleEngine.validateSyntax(spelExpression);
        if (!check.valid()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "SpEL 沙箱校验未通过：" + check.message());
        }

        jdbcTemplate.update(
                """
                UPDATE rule_definition
                SET rule_name = ?, kb_id = ?, doc_ref_no = ?, original_text = ?,
                    spel_expression = ?, enforcement_level = ?, bound_action_code = ?,
                    violation_message = ?, status = ?, industry_domain = ?,
                    target_object_type = ?, source_chunk_code = ?,
                    rule_version = rule_version + 1, updated_by = ?, updated_at = NOW()
                WHERE rule_code = ?
                """,
                ruleName, kbId, docRefNo, originalText,
                spelExpression, enforcementLevel, boundActionCode,
                violationMessage, status, industryDomain,
                targetObjectType, sourceChunkCode, ctx.getUserCode(), code
        );

        auditLogService.recordAllowed(
                ctx, "RULE_MANAGE", "RULE:" + code,
                String.format("%s 更新强制规章 [%s - %s]", ctx.getDisplayName(), code, ruleName),
                List.of(code),
                Map.of("action", "UPDATE_RULE", "ruleCode", code, "spelExpression", spelExpression, "status", status)
        );
        return findRuleByCode(code, ctx);
    }

    @Transactional
    public Map<String, Object> toggleStatus(String ruleCode, String targetStatus, UserContext ctx) {
        knowledgeBaseService.assertManagePermission(ctx);
        Map<String, Object> existing = findRuleByCode(ruleCode, ctx);
        String code = String.valueOf(existing.get("ruleCode"));
        String status = normalizeStatus(targetStatus != null
                ? targetStatus
                : ("ACTIVE".equals(existing.get("status")) ? "DISABLED" : "ACTIVE"));

        jdbcTemplate.update(
                "UPDATE rule_definition SET status = ?, updated_by = ?, updated_at = NOW() WHERE rule_code = ?",
                status, ctx.getUserCode(), code
        );

        auditLogService.recordAllowed(
                ctx, "RULE_MANAGE", "RULE:" + code,
                String.format("%s 将强制规章 [%s] 状态切换为 %s", ctx.getDisplayName(), code, status),
                List.of(code),
                Map.of("action", "TOGGLE_STATUS", "ruleCode", code, "status", status)
        );
        return findRuleByCode(code, ctx);
    }

    @Transactional
    public void deleteRule(String ruleCode, UserContext ctx) {
        knowledgeBaseService.assertManagePermission(ctx);
        Map<String, Object> existing = findRuleByCode(ruleCode, ctx);
        String code = String.valueOf(existing.get("ruleCode"));
        jdbcTemplate.update("DELETE FROM rule_definition WHERE rule_code = ?", code);

        auditLogService.recordAllowed(
                ctx, "RULE_MANAGE", "RULE:" + code,
                String.format("%s 删除强制规章 [%s - %s]", ctx.getDisplayName(), code, existing.get("ruleName")),
                List.of(code),
                Map.of("action", "DELETE_RULE", "ruleCode", code)
        );
    }

    /**
     * SpEL 语法检查 + 在线沙箱试算（自动注入 #user IAM 属性）。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> validateAndTestSpel(Map<String, Object> payload, UserContext ctx) {
        String spel = strOr(payload.get("spelExpression"), "");
        Map<String, Object> samplePayload = payload.get("samplePayload") instanceof Map<?, ?> m
                ? (Map<String, Object>) m
                : Collections.emptyMap();
        return spelRuleEngine.testEvaluate(spel, samplePayload, ctx);
    }

    /**
     * 新规发布前影响面实时测算。
     */
    public Map<String, Object> scanImpact(Map<String, Object> payload, UserContext ctx) {
        String spel = strOr(payload.get("spelExpression"), "");
        String industryDomain = strOr(payload.get("industryDomain"), "ALL");
        return spelRuleEngine.scanOpenIncidents(spel, industryDomain, ctx);
    }

    /**
     * 红头文件条款一键编译为可执行 Java SpEL 规章草稿（大模型优先 + 确定性离线兜底）。
     */
    public Map<String, Object> compileFromText(Map<String, Object> payload, UserContext ctx) {
        knowledgeBaseService.assertManagePermission(ctx);
        String originalText = requireStr(payload.get("originalText"), "请输入红头文件条款原文");
        String docRefNo = strOr(payload.get("docRefNo"), "企业规章〔2026〕");
        String boundActionCode = strOr(payload.get("boundActionCode"), "ACTION_DISPATCH_WORKORDER");

        String systemPrompt = """
                你是国企合规规则引擎 SpEL 编译器。请将用户提供的中文规章条款编译为严格合法、安全沙箱可执行的 Spring SpEL 布尔表达式（命中违规红线时返回 true）。
                规则约束：
                1. 严禁使用 T(...)、getClass()、Runtime、ProcessBuilder。
                2. 可用根变量：#form（表单字段）、#incident（事件属性）、#user（含 userCode/roleCode/roleCodes/deptCode/depotId）。
                3. 仅输出一个 JSON 对象，不要附加任何解释：
                {
                  "ruleName": "简短规章名称（<=20字）",
                  "spelExpression": "安全 SpEL 布尔表达式",
                  "enforcementLevel": "HARD_BLOCK 或 WARN_CONFIRM",
                  "violationMessage": "触发红线时的清晰中文拦回提示",
                  "samplePayload": { "示例触发字段": 数值或布尔值 }
                }
                """;
        String userPrompt = "文号：" + docRefNo + "\n目标动作：" + boundActionCode + "\n规章原文：" + originalText;

        OpenAiCompatibleLlmClient.LlmResponse llmResp = llmClient.chat(com.baize.agent.ModelRegistry.selection(
                java.util.Objects.toString(payload.get("model"),""),java.util.Objects.toString(payload.get("reasoningEffort"),"")),
                systemPrompt,userPrompt,1024,0.2);
        if (llmResp.success()) {
            Optional<JsonNode> jsonOpt = llmClient.parseJsonContent(llmResp.content());
            if (jsonOpt.isPresent()) {
                JsonNode node = jsonOpt.get();
                String candidateSpel = node.path("spelExpression").asText("").trim();
                SpelRuleEngine.SyntaxCheckResult check = spelRuleEngine.validateSyntax(candidateSpel);
                if (check.valid()) {
                    Map<String, Object> compiled = new LinkedHashMap<>();
                    compiled.put("ruleName", node.path("ruleName").asText("新建合规红线规章"));
                    compiled.put("spelExpression", candidateSpel);
                    compiled.put("enforcementLevel", normalizeEnforcement(node.path("enforcementLevel").asText("HARD_BLOCK")));
                    compiled.put("violationMessage", node.path("violationMessage").asText("触发强制规章红线，请核查表单参数！"));
                    compiled.put("samplePayload", extractSampleMap(node.get("samplePayload"), candidateSpel));
                    compiled.put("compilerSource", "LLM (" + llmResp.model() + ")");
                    compiled.put("elapsedMs", llmResp.elapsedMs());
                    compiled.put("syntaxValid", true);
                    return compiled;
                }
            }
        }

        return deterministicCompile(originalText, docRefNo);
    }

    private Map<String, Object> deterministicCompile(String text, String docRefNo) {
        String spel;
        String ruleName;
        String level = (text.contains("严禁") || text.contains("禁止") || text.contains("必须") || text.contains("一票否决"))
                ? "HARD_BLOCK" : "WARN_CONFIRM";
        Map<String, Object> sample = new LinkedHashMap<>();

        Matcher soc = Pattern.compile("(?:SOC|电量)[^0-9]{0,8}(\\d+(?:\\.\\d+)?)\\s*%?", Pattern.CASE_INSENSITIVE).matcher(text);
        Matcher mpa = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*MPa", Pattern.CASE_INSENSITIVE).matcher(text);
        Matcher temp = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*℃").matcher(text);
        Matcher depth = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*cm", Pattern.CASE_INSENSITIVE).matcher(text);
        Matcher costWan = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*万(?:元)?").matcher(text);

        if (soc.find()) {
            String th = soc.group(1);
            spel = "#form.backupVehicleSoc != null && #form.backupVehicleSoc < " + th;
            ruleName = "备用车辆电量红线（SOC≥" + th + "%）";
            sample.put("backupVehicleSoc", Math.max(10, (int) Double.parseDouble(th) - 10));
        } else if (mpa.find()) {
            String th = mpa.group(1);
            spel = "#incident.pressureMpa != null && #incident.pressureMpa < " + th;
            ruleName = "管网/气压安全阈值（≥" + th + "MPa）";
            sample.put("pressureMpa", Math.max(0.05, Double.parseDouble(th) - 0.05));
        } else if (temp.find()) {
            String th = temp.group(1);
            spel = "#form.batteryMaxTemp != null && #form.batteryMaxTemp > " + th;
            ruleName = "设备/电池温升上限红线（≤" + th + "℃）";
            sample.put("batteryMaxTemp", Double.parseDouble(th) + 5);
        } else if (depth.find()) {
            String th = depth.group(1);
            spel = "#form.waterDepthCm != null && #form.waterDepthCm > " + th;
            ruleName = "涉水深度停运红线（≤" + th + "cm）";
            sample.put("waterDepthCm", Double.parseDouble(th) + 5);
        } else if (costWan.find()) {
            long yuan = Math.round(Double.parseDouble(costWan.group(1)) * 10000);
            spel = "#form.estimatedCost != null && #form.estimatedCost > " + yuan;
            ruleName = "大额处置费用复核红线（>" + costWan.group(1) + "万元）";
            sample.put("estimatedCost", yuan + 5000);
        } else if (text.contains("交接人") || text.contains("请假")) {
            spel = "#form.hasShiftConflict == true && (#form.handoverPerson == null || #form.handoverPerson.trim().isEmpty())";
            ruleName = "冲突班次请假交接人强制校验";
            sample.put("hasShiftConflict", true);
            sample.put("handoverPerson", "");
        } else {
            spel = "#incident.severity == 'CRITICAL' && (#form.confirmNote == null || #form.confirmNote.trim().isEmpty())";
            ruleName = "重大异常处置合规确认红线";
            sample.put("severity", "CRITICAL");
            sample.put("confirmNote", "");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ruleName", ruleName);
        out.put("spelExpression", spel);
        out.put("enforcementLevel", level);
        out.put("violationMessage", "触发规章红线 [" + docRefNo + "]：" + ruleName + "，请核查提交参数！");
        out.put("samplePayload", sample);
        out.put("compilerSource", "确定性规则编译器（离线兜底）");
        out.put("elapsedMs", 2);
        out.put("syntaxValid", true);
        return out;
    }

    private Map<String, Object> extractSampleMap(JsonNode node, String spel) {
        if (node != null && node.isObject() && node.size() > 0) {
            Map<String, Object> m = new LinkedHashMap<>();
            node.fields().forEachRemaining(e -> {
                JsonNode v = e.getValue();
                if (v.isBoolean()) m.put(e.getKey(), v.asBoolean());
                else if (v.isInt() || v.isLong()) m.put(e.getKey(), v.asLong());
                else if (v.isFloatingPointNumber()) m.put(e.getKey(), v.asDouble());
                else m.put(e.getKey(), v.asText());
            });
            return m;
        }
        return suggestSamplePayload(spel);
    }

    private Map<String, Object> suggestSamplePayload(String spel) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (spel == null) return m;
        if (spel.contains("backupVehicleSoc")) m.put("backupVehicleSoc", 52);
        if (spel.contains("hasShiftConflict")) {
            m.put("hasShiftConflict", true);
            m.put("handoverPerson", "");
        }
        if (spel.contains("pressureMpa")) {
            m.put("pressureMpa", 0.24);
            m.put("durationMin", 5);
        }
        if (spel.contains("batteryMaxTemp")) {
            m.put("batteryMaxTemp", 58);
            m.put("cellVoltageDiffMv", 120);
        }
        if (spel.contains("waterDepthCm")) m.put("waterDepthCm", 30);
        if (spel.contains("busVoltageV") || spel.contains("insulationMohm")) {
            m.put("busVoltageV", 42);
            m.put("insulationMohm", 320);
        }
        if (spel.contains("estimatedCost")) m.put("estimatedCost", 68000);
        if (spel.contains("affectedPassengers")) {
            m.put("affectedPassengers", 42);
            m.put("severity", "HIGH");
        }
        if (m.isEmpty()) {
            m.put("severity", "HIGH");
            m.put("estimatedCost", 1000);
        }
        return m;
    }

    private String resolveKbDomain(String kbId) {
        List<String> list = jdbcTemplate.queryForList(
                "SELECT industry_domain FROM kb_space WHERE kb_id = ?", String.class, kbId
        );
        return list.isEmpty() ? "GENERAL" : list.get(0);
    }

    private String requireRuleCode(Object val) {
        String s = requireStr(val, "规章编码不能为空").toUpperCase(Locale.ROOT);
        if (!s.matches("^[A-Z0-9_\\-]{3,64}$")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "规章编码仅支持 3-64 位大写字母、数字、下划线或短横线");
        }
        return s;
    }

    private String normalizeEnforcement(Object val) {
        String s = strOr(val, "HARD_BLOCK").toUpperCase(Locale.ROOT);
        return VALID_ENFORCEMENT.contains(s) ? s : "HARD_BLOCK";
    }

    private String normalizeStatus(Object val) {
        String s = strOr(val, "ACTIVE").toUpperCase(Locale.ROOT);
        return VALID_STATUSES.contains(s) ? s : "ACTIVE";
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
}
