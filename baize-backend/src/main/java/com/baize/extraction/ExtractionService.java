package com.baize.extraction;

import com.alibaba.excel.EasyExcel;
import com.baize.agent.OpenAiCompatibleLlmClient;
import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.ontology.OntologyKernelService;
import com.baize.rule.SpelRuleEngine;
import com.baize.security.UserContext;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 萃取工作台引擎（仅数智配置管理员可见）：
 * 1. EasyExcel 真实上传解析与脏数据体检；
 * 2. 调用公司 deep 大模型（+ 离线确定性兜底）生成四合一结构化草稿并落库；
 * 3. SpEL 沙箱毫秒级扫描全平台在途工单计算新规影响面；
 * 4. 单一数据库事务正式发布写入本体/规章/沙盘/知识库/轻托管实例。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExtractionService {

    private static final Pattern PLATE_PATTERN = Pattern.compile("^[京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼][A-Z][·•\\-]?[A-Z0-9]{5,6}$");

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final OpenAiCompatibleLlmClient llmClient;
    private final SpelRuleEngine spelRuleEngine;
    private final OntologyKernelService ontologyKernelService;
    private final AuditLogService auditLogService;

    public List<Map<String, Object>> listPresets() {
        return List.of(
                preset("water", "💧 水务泵站调研包", "WATER", "跨行业 10 秒复用",
                        "🎙️ 北一加压泵站跟岗访谈录音.mp3",
                        "“末梢压力一旦掉破 0.28MPa 超过 3 分钟，绝对不能让主泵超温硬扛，必须切 3# 备用机组保压并派抢修班检查变频器。”",
                        "📄 水务运字〔2026〕07号 红头文件.pdf",
                        "城市供水加压泵站应急保压调度规程第 7 条：出口压力骤降跌破 0.28MPa 持续 3 分钟以上时，优先启用健康度达标备用机组，15 分钟内完成抢修派单留痕。",
                        "🗂️ SCADA 监测库表结构 DDL",
                        "scada_pump_alarm(pump_id, station_id, pressure_mpa, inverter_temp, alarm_level)"),
                preset("bus", "📄 公交新红头文件", "TRANSIT", "新规编译上线",
                        "🎙️ 城西场站早高峰调度复盘录音.mp3",
                        "“以后早高峰纯电顶班车电量红线必须卡死 60%，低于 60% 的车绝不能顶 K12 干线，避免半路趴窝二次救援。”",
                        "📄 交集安字〔2026〕12号 红头文件.pdf",
                        "集团新能源公交运营安全红线第 12 条：顶班纯电备用车 SOC 严禁低于 60%，未填写预计恢复时间须自动锁入交接班待办。",
                        "🗂️ 排班与机务视图结构",
                        "v_bus_standby(plate_no, depot_id, soc_pct, run_status)"),
                preset("excel", "📊 无数字化 Excel 起手包", "TRANSIT", "零帧起手轻托管",
                        "🎙️ 老车队班组长口述交接现状.mp3",
                        "“我们老车队没上 ERP，台账全在 Excel 和纸质本里，经常车牌输错、维修记录断层，月底上报还要人工重新拼表。”",
                        "📄 基层台账规范化托管指引.pdf",
                        "上传混乱 Excel 自动执行空行、车牌正则、重复主键体检，一键托管为带权限、带审计的活本体，并随时支持导出标准 Excel。",
                        "📊 基层原始台账_2026Q4.xlsx（支持右侧直接上传你的真实表格）",
                        "列头：资产/车牌号, 故障或状态描述, 优先级, 所属场站（可空，自动按当前账号补齐）")
        );
    }

    /**
     * 真实解析上传的 .xlsx / .xls / .csv 台账文件并执行脏数据体检。
     */
    public Map<String, Object> inspectUploadedExcel(MultipartFile file, UserContext ctx) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先选择需要体检的 Excel (.xlsx/.xls) 或 CSV 文件");
        }
        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload.xlsx";
        String lower = fileName.toLowerCase(Locale.ROOT);

        List<Map<Integer, String>> rawRows = new ArrayList<>();
        try {
            if (lower.endsWith(".csv")) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String[] parts = line.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", -1);
                        Map<Integer, String> rowMap = new LinkedHashMap<>();
                        for (int i = 0; i < parts.length; i++) {
                            rowMap.put(i, parts[i].replaceAll("^\"|\"$", "").trim());
                        }
                        rawRows.add(rowMap);
                    }
                }
            } else {
                List<Map<Integer, String>> read = EasyExcel.read(file.getInputStream()).headRowNumber(0).sheet().doReadSync();
                if (read != null) {
                    rawRows.addAll(read);
                }
            }
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "文件解析失败，请确认是有效的 .xlsx/.xls/.csv 文件: " + e.getMessage());
        }

        if (rawRows.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传的文件内容为空");
        }

        // 第一行为表头
        Map<Integer, String> headerRow = rawRows.get(0);
        List<String> headers = new ArrayList<>();
        int colCount = headerRow.keySet().stream().mapToInt(Integer::intValue).max().orElse(0) + 1;
        for (int c = 0; c < colCount; c++) {
            String h = headerRow.getOrDefault(c, "列" + (c + 1));
            headers.add(h == null || h.isBlank() ? "列" + (c + 1) : h.trim());
        }

        int blankRowCount = 0;
        int duplicateCount = 0;
        int autoFilledDepotCount = 0;
        int formatWarningCount = 0;
        Set<String> seenKeys = new HashSet<>();
        List<String> issues = new ArrayList<>();
        List<Map<String, Object>> cleanedRows = new ArrayList<>();

        for (int i = 1; i < rawRows.size(); i++) {
            Map<Integer, String> row = rawRows.get(i);
            boolean allBlank = row == null || row.values().stream().allMatch(v -> v == null || v.isBlank());
            if (allBlank) {
                blankRowCount++;
                issues.add("第 " + (i + 1) + " 行：空行（已自动清理）");
                continue;
            }
            Map<String, Object> record = new LinkedHashMap<>();
            for (int c = 0; c < headers.size(); c++) {
                String val = row.get(c);
                record.put(headers.get(c), val != null ? val.trim() : "");
            }

            String primaryKey = String.valueOf(record.values().iterator().next()).trim();
            if (!primaryKey.isEmpty() && !seenKeys.add(primaryKey)) {
                duplicateCount++;
                issues.add("第 " + (i + 1) + " 行：主键 [" + primaryKey + "] 重复（已标红合并去重）");
                continue;
            }
            // 车牌格式检测（仅当列名含车牌/资产且长度接近车牌时提示）
            if (!headers.isEmpty() && (headers.get(0).contains("车牌") || headers.get(0).contains("plate"))
                    && !primaryKey.isEmpty() && !PLATE_PATTERN.matcher(primaryKey).matches()) {
                formatWarningCount++;
                issues.add("第 " + (i + 1) + " 行：车牌号 [" + primaryKey + "] 格式疑似异常，请人工复核");
            }

            boolean hasDepot = record.entrySet().stream()
                    .anyMatch(e -> (e.getKey().contains("场站") || e.getKey().toLowerCase().contains("depot"))
                            && !String.valueOf(e.getValue()).isBlank());
            if (!hasDepot) {
                autoFilledDepotCount++;
                record.put("所属场站", ctx.getDepotName());
                record.put("depotId", ctx.getDepotId());
            }
            cleanedRows.add(record);
        }

        if (issues.isEmpty()) {
            issues.add("体检通过：未检出空行或重复主键，数据规范度 100%");
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("fileName", fileName);
        report.put("headers", headers);
        report.put("totalDataRows", Math.max(0, rawRows.size() - 1));
        report.put("validRows", cleanedRows.size());
        report.put("blankRowCount", blankRowCount);
        report.put("duplicateCount", duplicateCount);
        report.put("formatWarningCount", formatWarningCount);
        report.put("autoFilledDepotCount", autoFilledDepotCount);
        report.put("issues", issues);
        report.put("cleanedRows", cleanedRows.stream().limit(50).toList());
        report.put("schemaSummary", "Excel[" + fileName + "](" + String.join(", ", headers) + ") · 有效行 " + cleanedRows.size() + " 条");
        return report;
    }

    /**
     * 调用公司 deep 大模型（+ 离线确定性兜底）萃取四合一结构化配置草稿并持久化到 extraction_draft。
     */
    @Transactional
    public Map<String, Object> extractFourInOneDraft(Map<String, Object> req, UserContext ctx) {
        String presetId = strOr(req.get("presetId"), "custom");
        String industryDomain = strOr(req.get("industryDomain"), "water".equals(presetId) ? "WATER" : "TRANSIT");
        String audioText = strOr(req.get("audioText"), "");
        String docText = strOr(req.get("docText"), "");
        String schemaText = strOr(req.get("schemaText"), "");
        String draftTitle = strOr(req.get("draftTitle"),
                "water".equals(presetId) ? "水务加压泵站应急抢修四合一萃取草稿"
                        : "excel".equals(presetId) ? "无数字化基层 Excel 轻托管四合一草稿"
                        : "公交运营安全规章与本体四合一萃取草稿");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> uploadedRows = req.get("cleanedRows") instanceof List<?> l
                ? (List<Map<String, Object>>) l : List.of();

        String systemPrompt = """
                你是「白泽」国企通用业务协同平台的「萃取工作台」专家引擎。
                请根据一线访谈录音、红头文件原文与老系统表结构/Excel，萃取为标准 JSON（不要输出多余解释，只输出合法 JSON 对象），结构必须严格如下：
                {
                  "draftTitle": "草稿标题",
                  "objectTypes": [
                    {
                      "typeCode": "英文驼峰编码如 WaterPump",
                      "typeName": "中文名称",
                      "industryDomain": "WATER 或 TRANSIT",
                      "adapterMode": "HOSTED_LEDGER 或 MOCK_LEGACY",
                      "fieldSchema": [{"key": "字段英文", "label": "字段中文"}]
                    }
                  ],
                  "rule": {
                    "ruleCode": "RULE-XXX-01",
                    "ruleName": "规章简称",
                    "kbId": "KB_WATER_OPS 或 KB_BUS_SAFE",
                    "docRefNo": "红头文件文号",
                    "originalText": "红头文件原文条款",
                    "spelExpression": "合法的Spring SpEL布尔表达式，使用 #incident / #form / #row 变量，禁止使用 T(...)",
                    "enforcementLevel": "HARD_BLOCK",
                    "boundActionCode": "ACTION_DISPATCH_WORKORDER",
                    "violationMessage": "触发拦截时的中文提示"
                  },
                  "simulation": {
                    "simCode": "SIM_XXX",
                    "simName": "双方案沙盘名称",
                    "industryDomain": "WATER 或 TRANSIT",
                    "triggerObjectType": "Incident",
                    "summary": "方案A vs 方案B 简述",
                    "strategyConfig": {
                      "simCode": "SIM_XXX",
                      "triggerObject": "Incident",
                      "plans": [
                        {
                          "planId": "PLAN_A",
                          "title": "方案A标题",
                          "metrics": [{"label": "影响范围", "expr": "0", "unit": "户/人"}, {"label": "额外成本", "expr": "340", "unit": "元"}],
                          "checkRules": ["RULE-XXX-01"],
                          "bindAction": "ACTION_DISPATCH_WORKORDER"
                        },
                        {
                          "planId": "PLAN_B",
                          "title": "方案B标题",
                          "metrics": [{"label": "影响范围", "expr": "1200", "unit": "户/人"}, {"label": "额外成本", "expr": "0", "unit": "元"}],
                          "checkRules": [],
                          "bindAction": "ACTION_DISPATCH_WORKORDER"
                        }
                      ]
                    }
                  },
                  "experience": {
                    "experienceTitle": "一线老师傅经验标题",
                    "experienceContent": "提炼后的可复用排障或处置步骤",
                    "savedMinutes": 90
                  }
                }
                """;

        String userPrompt = String.format(
                "行业域：%s\n【访谈录音转写】：%s\n【红头文件】：%s\n【表结构/Excel信息】：%s",
                industryDomain, audioText, docText, schemaText
        );

        long startMs = System.currentTimeMillis();
        OpenAiCompatibleLlmClient.LlmResponse llmResp = llmClient.chatDeep(systemPrompt, userPrompt);
        Map<String, Object> draftPayload = null;
        boolean llmUsed = false;
        String usedModel = "deterministic-fallback";

        if (llmResp.success()) {
            Optional<JsonNode> parsedOpt = llmClient.parseJsonContent(llmResp.content());
            if (parsedOpt.isPresent()) {
                draftPayload = objectMapper.convertValue(parsedOpt.get(), new TypeReference<>() {});
                llmUsed = true;
                usedModel = llmResp.model();
            }
        }

        if (draftPayload == null) {
            draftPayload = buildDeterministicFallbackPayload(presetId, industryDomain, draftTitle, docText);
        } else {
            // 校验 LLM 生成的 SpEL 表达式是否合法；若不合法则替换为安全可执行表达式
            @SuppressWarnings("unchecked")
            Map<String, Object> ruleMap = draftPayload.get("rule") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : null;
            if (ruleMap != null) {
                String expr = strOr(ruleMap.get("spelExpression"), "");
                if (!spelRuleEngine.validateSyntax(expr).valid()) {
                    ruleMap.put("spelExpression", defaultSpelForDomain(presetId, industryDomain));
                }
            }
        }

        if (!uploadedRows.isEmpty()) {
            draftPayload.put("hostedInstances", uploadedRows);
        }

        String draftCode = "DRAFT-" + industryDomain + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String finalTitle = strOr(draftPayload.get("draftTitle"), draftTitle);
        List<String> sources = List.of(
                "访谈素材(" + audioText.length() + "字)",
                "红头文件(" + docText.length() + "字)",
                "数据结构(" + schemaText.length() + "字)"
        );

        jdbcTemplate.update(
                """
                INSERT INTO extraction_draft (
                    draft_code, draft_title, industry_domain, source_materials, draft_payload, impact_scan_result, status, created_by
                ) VALUES (?, ?, ?, ?::jsonb, ?::jsonb, '{}'::jsonb, 'DRAFT', ?)
                """,
                draftCode, finalTitle, industryDomain, toJson(sources), toJson(draftPayload), ctx.getUserCode()
        );

        auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "EXTRACTION_DRAFT:" + draftCode,
                String.format("%s 在萃取工作台生成四合一草稿 [%s]（模型：%s）", ctx.getDisplayName(), draftCode, usedModel),
                List.of(),
                Map.of("draftCode", draftCode, "llmUsed", llmUsed, "model", usedModel)
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("draftCode", draftCode);
        result.put("draftTitle", finalTitle);
        result.put("industryDomain", industryDomain);
        result.put("status", "DRAFT");
        result.put("draftPayload", draftPayload);
        result.put("llmUsed", llmUsed);
        result.put("model", usedModel);
        result.put("elapsedMs", System.currentTimeMillis() - startMs);
        return result;
    }

    public List<Map<String, Object>> listDrafts() {
        return jdbcTemplate.query(
                """
                SELECT draft_code, draft_title, industry_domain,
                       source_materials::text AS source_materials,
                       draft_payload::text AS draft_payload,
                       impact_scan_result::text AS impact_scan_result,
                       status, created_by, published_by, created_at, published_at
                FROM extraction_draft
                ORDER BY id DESC
                LIMIT 30
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("draftCode", rs.getString("draft_code"));
                    row.put("draftTitle", rs.getString("draft_title"));
                    row.put("industryDomain", rs.getString("industry_domain"));
                    row.put("sourceMaterials", parseAny(rs.getString("source_materials"), List.of()));
                    row.put("draftPayload", parseAny(rs.getString("draft_payload"), Map.of()));
                    row.put("impactScanResult", parseAny(rs.getString("impact_scan_result"), Map.of()));
                    row.put("status", rs.getString("status"));
                    row.put("createdBy", rs.getString("created_by"));
                    row.put("publishedBy", rs.getString("published_by"));
                    row.put("createdAt", rs.getObject("created_at") != null ? rs.getObject("created_at").toString() : null);
                    row.put("publishedAt", rs.getObject("published_at") != null ? rs.getObject("published_at").toString() : null);
                    return row;
                }
        );
    }

    @Transactional
    public Map<String, Object> updateDraft(String draftCode, Map<String, Object> body, UserContext ctx) {
        Map<String, Object> existing = loadDraftOrThrow(draftCode);
        String title = strOr(body.get("draftTitle"), String.valueOf(existing.get("draftTitle")));
        Object payload = body.containsKey("draftPayload") ? body.get("draftPayload") : existing.get("draftPayload");

        jdbcTemplate.update(
                """
                UPDATE extraction_draft
                SET draft_title = ?, draft_payload = ?::jsonb, status = 'REVIEWED'
                WHERE draft_code = ?
                """,
                title, toJson(payload), draftCode
        );
        return loadDraftOrThrow(draftCode);
    }

    /**
     * 真 10ms 新规影响面扫描：用 SpelRuleEngine 扫描全部在途工单。
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> runImpactScan(String draftCode, String overrideSpel, UserContext ctx) {
        Map<String, Object> draft = loadDraftOrThrow(draftCode);
        String domain = String.valueOf(draft.get("industryDomain"));
        Map<String, Object> payload = draft.get("draftPayload") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        Map<String, Object> rule = payload.get("rule") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();

        String spel = (overrideSpel != null && !overrideSpel.isBlank())
                ? overrideSpel.trim()
                : strOr(rule.get("spelExpression"), defaultSpelForDomain("custom", domain));

        Map<String, Object> scanResult = spelRuleEngine.scanOpenIncidents(spel, domain);
        jdbcTemplate.update(
                "UPDATE extraction_draft SET impact_scan_result = ?::jsonb WHERE draft_code = ?",
                toJson(scanResult), draftCode
        );
        return scanResult;
    }

    /**
     * 单一数据库事务：把四合一萃取草稿正式写入线上本体/规章/沙盘/知识库与轻托管实例表。
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> publishDraft(String draftCode, UserContext ctx) {
        Map<String, Object> draft = loadDraftOrThrow(draftCode);
        String domain = String.valueOf(draft.get("industryDomain"));
        Map<String, Object> payload = draft.get("draftPayload") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();

        int publishedTypes = 0;
        int publishedRules = 0;
        int publishedSims = 0;
        int publishedInstances = 0;

        // 1. 发布元本体对象
        if (payload.get("objectTypes") instanceof List<?> types) {
            for (Object item : types) {
                if (item instanceof Map<?, ?> raw) {
                    Map<String, Object> t = new LinkedHashMap<>((Map<String, Object>) raw);
                    if (t.get("typeCode") != null && !String.valueOf(t.get("typeCode")).isBlank()) {
                        t.putIfAbsent("industryDomain", domain);
                        t.putIfAbsent("adapterMode", "HOSTED_LEDGER");
                        ontologyKernelService.upsertObjectType(t, ctx);
                        publishedTypes++;
                    }
                }
            }
        }

        // 2. 发布强制规章 ⚖️ RULES + 知识库红头文件切片
        String publishedRuleCode = null;
        if (payload.get("rule") instanceof Map<?, ?> rawRule) {
            Map<String, Object> r = (Map<String, Object>) rawRule;
            String rc = strOr(r.get("ruleCode"), "RULE-" + domain + "-01");
            String spel = strOr(r.get("spelExpression"), defaultSpelForDomain("custom", domain));
            SpelRuleEngine.SyntaxCheckResult check = spelRuleEngine.validateSyntax(spel);
            if (!check.valid()) {
                throw new BizException(ErrorCode.BAD_REQUEST, "发布阻断：" + check.message());
            }
            String kbId = strOr(r.get("kbId"), "WATER".equalsIgnoreCase(domain) ? "KB_WATER_OPS" : "KB_BUS_SAFE");
            String docRef = strOr(r.get("docRefNo"), "萃取发布文号〔2026〕");
            String origText = strOr(r.get("originalText"), String.valueOf(draft.get("draftTitle")));
            String ruleName = strOr(r.get("ruleName"), rc);
            jdbcTemplate.update(
                    """
                    INSERT INTO rule_definition (
                        rule_code, rule_name, kb_id, doc_ref_no, original_text,
                        spel_expression, enforcement_level, bound_action_code, violation_message, status
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE')
                    ON CONFLICT (rule_code) DO UPDATE SET
                        rule_name = EXCLUDED.rule_name,
                        original_text = EXCLUDED.original_text,
                        spel_expression = EXCLUDED.spel_expression,
                        violation_message = EXCLUDED.violation_message,
                        updated_at = NOW()
                    """,
                    rc, ruleName, kbId, docRef, origText, spel,
                    strOr(r.get("enforcementLevel"), "HARD_BLOCK"),
                    strOr(r.get("boundActionCode"), "ACTION_DISPATCH_WORKORDER"),
                    strOr(r.get("violationMessage"), "触发红线 [" + rc + "]：" + ruleName)
            );
            publishedRuleCode = rc;
            publishedRules++;

            // 同步入分类知识库
            jdbcTemplate.update(
                    """
                    INSERT INTO kb_document_chunk (
                        chunk_code, kb_id, kb_name, doc_type, scene_description, doc_title, doc_ref_no, content, security_level
                    ) VALUES (?, ?, ?, 'RULES', ?, ?, ?, ?, 'INTERNAL')
                    ON CONFLICT (chunk_code) DO UPDATE SET
                        doc_title = EXCLUDED.doc_title,
                        content = EXCLUDED.content
                    """,
                    "KB-EXT-" + rc,
                    kbId,
                    "WATER".equalsIgnoreCase(domain) ? "水务泵站保压与抢修库" : "公交运营安全与调度库",
                    "适用场景：" + ruleName + "、" + domain + " 业务应急合规校验",
                    ruleName, docRef, origText
            );
        }

        // 3. 发布零代码双方案沙盘策略
        if (payload.get("simulation") instanceof Map<?, ?> rawSim) {
            Map<String, Object> s = (Map<String, Object>) rawSim;
            String simCode = strOr(s.get("simCode"), "SIM_" + domain + "_AUTO");
            Map<String, Object> simBody = new LinkedHashMap<>();
            simBody.put("simCode", simCode);
            simBody.put("simName", strOr(s.get("simName"), String.valueOf(draft.get("draftTitle"))));
            simBody.put("industryDomain", domain);
            simBody.put("triggerObjectType", strOr(s.get("triggerObjectType"), "Incident"));
            simBody.put("strategyConfig", s.getOrDefault("strategyConfig", Map.of("simCode", simCode, "plans", List.of())));
            ontologyKernelService.upsertSimulationStrategy(simCode, simBody, ctx);
            publishedSims++;
        }

        // 4. 若包含上传的 Excel 体检有效行，正式落盘轻托管本体实例
        if (payload.get("hostedInstances") instanceof List<?> rows) {
            for (Object item : rows) {
                if (item instanceof Map<?, ?> rawRow) {
                    Map<String, Object> row = (Map<String, Object>) rawRow;
                    String firstVal = row.values().stream().findFirst().map(String::valueOf).orElse("基层托管台账");
                    Map<String, Object> instReq = new LinkedHashMap<>();
                    instReq.put("objectTypeCode", "Incident");
                    instReq.put("industryDomain", domain);
                    instReq.put("title", firstVal + "（Excel 轻托管导入）");
                    instReq.put("status", "OPEN");
                    instReq.put("severity", "MEDIUM");
                    instReq.put("depotId", strOr(row.get("depotId"), ctx.getDepotId()));
                    instReq.put("depotName", strOr(row.get("所属场站"), ctx.getDepotName()));
                    Map<String, Object> props = new LinkedHashMap<>(row);
                    props.putIfAbsent("assetCode", firstVal);
                    props.putIfAbsent("faultSummary", "由基层 Excel 一键轻托管导入，已通过脏数据体检");
                    instReq.put("properties", props);
                    ontologyKernelService.createInstance(instReq, ctx);
                    publishedInstances++;
                }
            }
        }

        // 5. 标记草稿为已发布
        jdbcTemplate.update(
                """
                UPDATE extraction_draft
                SET status = 'PUBLISHED', published_by = ?, published_at = NOW()
                WHERE draft_code = ?
                """,
                ctx.getUserCode(), draftCode
        );

        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "EXTRACTION_PUBLISH:" + draftCode,
                String.format("%s 核对签发萃取草稿 [%s]：发布元本体 %d / 规章 %d / 沙盘 %d / 轻托管实例 %d",
                        ctx.getDisplayName(), draftCode, publishedTypes, publishedRules, publishedSims, publishedInstances),
                publishedRuleCode != null ? List.of(publishedRuleCode) : List.of(),
                Map.of("draftCode", draftCode, "types", publishedTypes, "rules", publishedRules, "sims", publishedSims, "instances", publishedInstances)
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("draftCode", draftCode);
        result.put("status", "PUBLISHED");
        result.put("publishedTypes", publishedTypes);
        result.put("publishedRules", publishedRules);
        result.put("publishedSims", publishedSims);
        result.put("publishedInstances", publishedInstances);
        result.put("traceId", traceId);
        return result;
    }

    private Map<String, Object> loadDraftOrThrow(String draftCode) {
        List<Map<String, Object>> rows = jdbcTemplate.query(
                """
                SELECT draft_code, draft_title, industry_domain,
                       draft_payload::text AS draft_payload,
                       impact_scan_result::text AS impact_scan_result,
                       status
                FROM extraction_draft
                WHERE draft_code = ?
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("draftCode", rs.getString("draft_code"));
                    m.put("draftTitle", rs.getString("draft_title"));
                    m.put("industryDomain", rs.getString("industry_domain"));
                    m.put("draftPayload", parseAny(rs.getString("draft_payload"), Map.of()));
                    m.put("impactScanResult", parseAny(rs.getString("impact_scan_result"), Map.of()));
                    m.put("status", rs.getString("status"));
                    return m;
                },
                draftCode
        );
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到萃取草稿: " + draftCode);
        }
        return rows.get(0);
    }

    private Map<String, Object> buildDeterministicFallbackPayload(String presetId, String domain, String title, String docText) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("draftTitle", title);
        boolean isWater = "WATER".equalsIgnoreCase(domain) || "water".equals(presetId);

        payload.put("objectTypes", List.of(Map.of(
                "typeCode", isWater ? "WaterPump" : "HostedBusLedger",
                "typeName", isWater ? "加压泵站机组" : "基层公交轻托管台账",
                "industryDomain", domain,
                "adapterMode", "HOSTED_LEDGER",
                "fieldSchema", isWater
                        ? List.of(Map.of("key", "pumpId", "label", "机组编号"), Map.of("key", "pressureMpa", "label", "出口压力(MPa)"))
                        : List.of(Map.of("key", "plateNo", "label", "车牌号"), Map.of("key", "soc", "label", "剩余电量(%)"))
        )));

        String ruleCode = isWater ? "RULE-WATER-07" : ("excel".equals(presetId) ? "RULE-EXCEL-01" : "RULE-SAFE-12");
        payload.put("rule", new LinkedHashMap<>(Map.of(
                "ruleCode", ruleCode,
                "ruleName", isWater ? "泵站出口低压保压切换红线" : "新能源公交安全运营与台账红线",
                "kbId", isWater ? "KB_WATER_OPS" : "KB_BUS_SAFE",
                "docRefNo", isWater ? "水务运字〔2026〕07号" : "交集安字〔2026〕12号",
                "originalText", docText.isBlank() ? "出口压力骤降或电量不达标时触发合规拦截并优先切换达标备用资源。" : docText,
                "spelExpression", defaultSpelForDomain(presetId, domain),
                "enforcementLevel", "HARD_BLOCK",
                "boundActionCode", "ACTION_DISPATCH_WORKORDER",
                "violationMessage", "触发规章 [" + ruleCode + "] 合规红线，请优先选用达标备用资源！"
        )));

        String simCode = isWater ? "SIM_WATER_PUMP" : "SIM_BUS_BREAKDOWN_V2";
        payload.put("simulation", Map.of(
                "simCode", simCode,
                "simName", isWater ? "加压泵站切备泵 vs 降压保供双方案沙盘" : "公交备车顶班 vs 拉大间隔双方案沙盘",
                "industryDomain", domain,
                "triggerObjectType", "Incident",
                "summary", isWater
                        ? "方案 A：切换 3# 达标备用泵（停水 0 户，成本 340 元） vs 方案 B：降压保供等待维修（影响高区 1200 户）"
                        : "方案 A：调配同场站 SOC≥60% 备用车顶班 vs 方案 B：拉大后续两班发车间隔",
                "strategyConfig", Map.of(
                        "simCode", simCode,
                        "triggerObject", "Incident",
                        "plans", List.of(
                                Map.of("planId", "PLAN_A", "title", isWater ? "方案 A：切换 3# 达标备用泵保压" : "方案 A：同场站达标备用车顶班",
                                        "metrics", List.of(Map.of("label", "影响户/人数", "expr", "0", "unit", isWater ? "户" : "人"), Map.of("label", "额外成本", "expr", isWater ? "340" : "120", "unit", "元")),
                                        "checkRules", List.of(ruleCode), "bindAction", "ACTION_DISPATCH_WORKORDER"),
                                Map.of("planId", "PLAN_B", "title", isWater ? "方案 B：降压保供等待维修" : "方案 B：拉大发车间隔消化客流",
                                        "metrics", List.of(Map.of("label", "影响户/人数", "expr", isWater ? "1200" : "42", "unit", isWater ? "户" : "人"), Map.of("label", "额外成本", "expr", "0", "unit", "元")),
                                        "checkRules", List.of(), "bindAction", "ACTION_DISPATCH_WORKORDER")
                        )
                )
        ));
        return payload;
    }

    private String defaultSpelForDomain(String presetId, String domain) {
        if ("WATER".equalsIgnoreCase(domain) || "water".equals(presetId)) {
            return "#incident.pressureMpa != null && #incident.pressureMpa < 0.28 && #incident.durationMin >= 3";
        }
        return "#incident.severity == 'HIGH' || (#form.backupVehicleSoc != null && #form.backupVehicleSoc < 60)";
    }

    private Map<String, Object> preset(String id, String tabLabel, String domain, String badge,
                                       String audioName, String audioText, String docName, String docText,
                                       String schemaName, String schemaText) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("tabLabel", tabLabel);
        m.put("industryDomain", domain);
        m.put("badge", badge);
        m.put("audioName", audioName);
        m.put("audioText", audioText);
        m.put("docName", docName);
        m.put("docText", docText);
        m.put("schemaName", schemaName);
        m.put("schemaText", schemaText);
        return m;
    }

    private Object parseAny(String json, Object fallback) {
        if (json == null || json.isBlank()) return fallback;
        try {
            return objectMapper.readValue(json, new TypeReference<Object>() {});
        } catch (Exception e) {
            return fallback;
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String strOr(Object v, String def) {
        if (v == null) return def;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? def : s;
    }
}
