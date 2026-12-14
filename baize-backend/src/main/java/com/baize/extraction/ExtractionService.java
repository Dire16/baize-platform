package com.baize.extraction;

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

import java.io.IOException;
import java.util.*;

/**
 * 萃取工作台引擎（仅数智配置管理员可见）：
 * 1. 多模态素材上传解析（录音归档、PDF/Word/文本抽取、Excel 脏数据体检）；
 * 2. 调用公司大模型（动态模型）生成五合一结构化 JSON 草稿（图元本体、本体关系、Action 动态表单、SpEL 合规规章、What-If 双方案沙盘）并落库；
 * 3. SpEL 沙箱毫秒级扫描全平台在途工单计算新规影响面；
 * 4. 单一数据库事务正式发布写入本体/关系/Action 表单/规章/沙盘/知识库/轻托管实例。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExtractionService {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final OpenAiCompatibleLlmClient llmClient;
    private final SpelRuleEngine spelRuleEngine;
    private final OntologyKernelService ontologyKernelService;
    private final AuditLogService auditLogService;
    private final MaterialParserService materialParserService;

    public List<Map<String, Object>> listPresets() {
        return List.of(
                preset("water", "水务泵站调研包", "WATER", "跨行业复用",
                        "北一加压泵站跟岗访谈录音.mp3",
                        "“末梢压力一旦掉破 0.28MPa 超过 3 分钟，绝对不能让主泵超温硬扛，必须切 3# 备用机组保压并派抢修班检查变频器。”",
                        "水务运字〔2026〕07号 红头文件.pdf",
                        "城市供水加压泵站应急保压调度规程第 7 条：出口压力骤降跌破 0.28MPa 持续 3 分钟以上时，优先启用健康度达标备用机组，15 分钟内完成抢修派单留痕。",
                        "SCADA 监测库表结构 DDL",
                        "scada_pump_alarm(pump_id, station_id, pressure_mpa, inverter_temp, alarm_level)"),
                preset("bus", "公交新红头文件", "TRANSIT", "新规编译",
                        "城西场站早高峰调度复盘录音.mp3",
                        "“以后早高峰纯电顶班车电量红线必须卡死 60%，低于 60% 的车绝不能顶 K12 干线，避免半路趴窝二次救援。”",
                        "交集安字〔2026〕12号 红头文件.pdf",
                        "集团新能源公交运营安全红线第 12 条：顶班纯电备用车 SOC 严禁低于 60%，未填写预计恢复时间须自动锁入交接班待办。",
                        "排班与机务视图结构",
                        "v_bus_standby(plate_no, depot_id, soc_pct, run_status)"),
                preset("excel", "无数字化 Excel 起手包", "TRANSIT", "轻托管台账",
                        "老车队班组长口述交接现状.mp3",
                        "“我们老车队没上 ERP，台账全在 Excel 和纸质本里，经常车牌输错、维修记录断层，月底上报还要人工重新拼表。”",
                        "基层台账规范化托管指引.pdf",
                        "上传混乱 Excel 自动执行空行、车牌正则、重复主键体检，一键托管为带权限、带审计的活本体，并随时支持导出标准 Excel。",
                        "基层原始台账_2026Q4.xlsx",
                        "列头：资产/车牌号, 故障或状态描述, 优先级, 所属场站（可空，自动按当前账号补齐）")
        );
    }

    /**
     * 统一多模态素材上传解析（录音 / PDF / DOCX / TXT / MD / SQL / JSON / Excel / CSV）。
     */
    public Map<String, Object> parseUploadedMaterial(MultipartFile file, UserContext ctx) {
        return materialParserService.parseUploadedMaterial(file, ctx);
    }

    public MaterialParserService.StoredMaterialFile loadStoredMaterial(String materialId, UserContext ctx) {
        return materialParserService.loadStoredMaterial(materialId, ctx);
    }

    /**
     * 兼容旧版 /upload-excel 接口。
     */
    public Map<String, Object> inspectUploadedExcel(MultipartFile file, UserContext ctx) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先选择需要体检的 Excel (.xlsx/.xls) 或 CSV 文件");
        }
        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload.xlsx";
        try {
            return materialParserService.inspectExcelBytes(fileName, file.getBytes(), ctx);
        } catch (IOException e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "读取文件失败: " + e.getMessage());
        }
    }

    @FunctionalInterface
    public interface StreamEventEmitter {
        void emit(String eventType, Object data);
    }

    /**
     * 调用公司大模型（动态模型，失败时兜底）将上传的录音、文档、表格与文字萃取为五合一结构化配置草稿并持久化到 extraction_draft。
     */
    @Transactional
    public Map<String, Object> extractFourInOneDraft(Map<String, Object> req, UserContext ctx) {
        return extractFourInOneDraftInternal(req, ctx, null);
    }

    /**
     * 流式萃取：实时推送阶段状态、大模型思考过程 (reasoning_content) 与结构化 JSON 生成进度，完成后落库并推送 done 事件。
     */
    public Map<String, Object> extractFourInOneDraftStream(
            Map<String, Object> req, UserContext ctx, StreamEventEmitter emitter) {
        return extractFourInOneDraftInternal(req, ctx, emitter);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractFourInOneDraftInternal(
            Map<String, Object> req, UserContext ctx, StreamEventEmitter emitter) {
        String presetId = strOr(req.get("presetId"), "custom");
        DomainInfo domainInfo = resolveIndustryDomain(req.get("industryDomain"));
        String industryDomain = domainInfo.domainCode();
        String preferredModel = com.baize.agent.ModelRegistry.selection(strOr(req.get("model"),""),strOr(req.get("reasoningEffort"),""));
        String customTitle = strOr(req.get("draftTitle"), "");

        String freeText = strOr(req.get("freeText"), "");
        String audioText = strOr(req.get("audioText"), "");
        String docText = strOr(req.get("docText"), "");
        String schemaText = strOr(req.get("schemaText"), "");

        List<Map<String, Object>> materials = req.get("materials") instanceof List<?> l
                ? (List<Map<String, Object>>) l : List.of();
        List<Map<String, Object>> uploadedRows = new ArrayList<>();
        List<Map<String,Object>> sheets = new ArrayList<>();

        // 查询当前行业域下已有的元本体与 Action 列表，供大模型建模时对齐关联关系
        List<String> existingDomainTypes = jdbcTemplate.query(
                "SELECT type_code, type_name FROM onto_object_type WHERE industry_domain = ? OR industry_domain = 'GENERAL' ORDER BY id ASC LIMIT 20",
                (rs, rowNum) -> rs.getString("type_code") + "(" + rs.getString("type_name") + ")",
                industryDomain
        );

        // 汇总所有上传素材（录音转写、文档正文、表格结构与样本行）与用户输入文字
        StringBuilder combinedPrompt = new StringBuilder();
        List<Map<String, Object>> sourceMaterialRecords = new ArrayList<>();
        StringBuilder docAccumulator = new StringBuilder();
        StringBuilder spokenInstructions = new StringBuilder(audioText);

        combinedPrompt.append("目标行业域：").append(domainInfo.domainName())
                .append(" (").append(industryDomain).append(")");
        if (!domainInfo.description().isBlank()) {
            combinedPrompt.append(" — ").append(domainInfo.description());
        }
        combinedPrompt.append("\n");
        if (!existingDomainTypes.isEmpty()) {
            combinedPrompt.append("该行业域已有图元本体（可用于建立 linkTypes 关联）：")
                    .append(String.join("、", existingDomainTypes)).append("\n");
        }
        if (!customTitle.isBlank()) {
            combinedPrompt.append("用户指定主题：").append(customTitle).append("\n");
        }

        for (Map<String, Object> mat : materials) {
            String matName = strOr(mat.get("fileName"), "未命名素材");
            String category = strOr(mat.get("category"), "DOCUMENT").toUpperCase(Locale.ROOT);
            String matText = strOr(mat.get("extractedText"), "");
            String transcript = strOr(mat.get("transcript"), "");
            String effectiveText = !transcript.isBlank() ? transcript : matText;
            if ("AUDIO".equals(category)) spokenInstructions.append("\n").append(effectiveText);

            Map<String, Object> storedMeta = new LinkedHashMap<>();
            storedMeta.put("materialId", strOr(mat.get("materialId"), ""));
            storedMeta.put("fileName", matName);
            storedMeta.put("category", category);
            storedMeta.put("extension", strOr(mat.get("extension"), ""));
            storedMeta.put("sizeBytes", mat.get("sizeBytes"));
            storedMeta.put("charCount", effectiveText.length());
            if (mat.get("audioUrl") != null) {
                storedMeta.put("audioUrl", mat.get("audioUrl"));
            }
            if (mat.get("durationSeconds") != null) {
                storedMeta.put("durationSeconds", mat.get("durationSeconds"));
            }
            sourceMaterialRecords.add(storedMeta);

            if (!effectiveText.isBlank()) {
                String sectionLabel = switch (category) {
                    case "AUDIO" -> "录音转写";
                    case "SPREADSHEET" -> "表格台账";
                    default -> "上传文档";
                };
                combinedPrompt.append("\n【").append(sectionLabel).append(" · ").append(matName).append("】\n");
                combinedPrompt.append(trimToMax(effectiveText, 8000)).append("\n");
                if ("DOCUMENT".equals(category)) {
                    docAccumulator.append(effectiveText).append("\n");
                }
            } else if ("AUDIO".equals(category)) {
                combinedPrompt.append("\n【录音附件 · ").append(matName).append("】（客户已上传原始录音文件，未附转写文本）\n");
            }

            if (mat.get("excelReport") instanceof Map<?,?> report) {
                var parts = report.get("sheets") instanceof List<?> list ? list : List.of(report);
                for (var part : parts) {
                    if (!(part instanceof Map<?,?> sheet) || !(sheet.get("cleanedRows") instanceof List<?> rows)
                            || !(sheet.get("validRows") instanceof Number count) || count.intValue()!=rows.size())
                        throw new BizException(ErrorCode.BAD_REQUEST,"表格有效行数不一致，请重新上传 "+matName);
                    if(rows.isEmpty()) continue;
                    sheets.add(Map.of("name",strOr(sheet.get("fileName"),matName),"headers",sheet.get("headers"),
                            "offset",uploadedRows.size(),"count",rows.size()));
                    for(var row:rows) uploadedRows.add((Map<String,Object>)row);
                }
            }
        }
        if (sheets.isEmpty() && req.get("cleanedRows") instanceof List<?> rows) {
            for (var row : rows) if(row instanceof Map<?,?> map) uploadedRows.add((Map<String,Object>)map);
        }

        if (!freeText.isBlank()) {
            combinedPrompt.append("\n【客户补充业务文字 / 调研纪要】\n").append(trimToMax(freeText, 8000)).append("\n");
            sourceMaterialRecords.add(Map.of(
                    "category", "TEXT",
                    "fileName", "文字输入",
                    "charCount", freeText.length()
            ));
        }
        if (!audioText.isBlank()) {
            combinedPrompt.append("\n【一线访谈录音转写】\n").append(trimToMax(audioText, 4000)).append("\n");
            sourceMaterialRecords.add(Map.of("category", "AUDIO_TEXT", "fileName", "访谈转写", "charCount", audioText.length()));
        }
        if (!docText.isBlank()) {
            combinedPrompt.append("\n【制度/红头文件条款】\n").append(trimToMax(docText, 4000)).append("\n");
            docAccumulator.append(docText).append("\n");
            sourceMaterialRecords.add(Map.of("category", "DOC_TEXT", "fileName", "规章条款", "charCount", docText.length()));
        }
        if (!schemaText.isBlank()) {
            combinedPrompt.append("\n【表结构 DDL / 台账字段】\n").append(trimToMax(schemaText, 4000)).append("\n");
            sourceMaterialRecords.add(Map.of("category", "SCHEMA_TEXT", "fileName", "数据结构", "charCount", schemaText.length()));
        }

        boolean hasAnyMaterial = !materials.isEmpty() || !freeText.isBlank()
                || !audioText.isBlank() || !docText.isBlank() || !schemaText.isBlank();
        if (!hasAnyMaterial) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先上传录音/文件，或在文字区输入业务调研素材后再萃取");
        }

        String defaultTitle = !customTitle.isBlank()
                ? customTitle
                : domainInfo.domainName() + "业务萃取草稿";

        combinedPrompt.append("\n【输出约束】请全程使用简体中文简要思考（严格控制在300字以内，用3~5条简短中文要点概括核心实体、关键字段、合规红线与双方案，严禁使用英文，严禁在思考过程中试写JSON片段），随后在正文直接输出一个完整、合法的JSON对象。\n");

        var requirements = FormRequirements.read(customTitle + "\n" + freeText);
        if (requirements.count()==0 && !spokenInstructions.toString().isBlank()) {
            requirements = FormRequirements.read(customTitle + "\n" + freeText + "\n" + spokenInstructions);
        }
        if (requirements.count()==0 && freeText.isBlank() && !docAccumulator.toString().isBlank()) {
            requirements = FormRequirements.read(customTitle + "\n" + docAccumulator);
        }
        combinedPrompt.append(requirements.prompt());
        String systemPrompt = buildExtractionSystemPrompt(industryDomain);
        String userPrompt = combinedPrompt.toString();

        if (emitter != null) {
            emitter.emit("stage", Map.of(
                    "stage", "PREPARE",
                    "label", "已装载素材与行业域上下文",
                    "domainName", domainInfo.domainName(),
                    "materialCount", sourceMaterialRecords.size()
            ));
            emitter.emit("stage", Map.of(
                    "stage", "THINKING",
                    "label", llmClient.resolve(preferredModel).name() + " 正在推理思考",
                    "model", preferredModel
            ));
        }

        long startMs = System.currentTimeMillis();
        OpenAiCompatibleLlmClient.LlmResponse llmResp = invokeExtractionLlm(preferredModel, systemPrompt, userPrompt, emitter);

        int totalTokens = llmResp.totalTokens();
        Map<String,Object> draftPayload = null;
        for (int attempt = 0; attempt < 2 && llmResp.success(); attempt++) {
            try {
                var candidate = extractValidDraftJson(llmResp);
                if (candidate.isEmpty()) {
                    if (!requirements.constrained()) break;
                    throw FormRequirements.invalid("模型没有返回完整表单");
                }
                SurveyFields.requireRawForm(candidate.get(), requirements);
                Map<String,Object> payload = objectMapper.convertValue(candidate.get(), new TypeReference<>() {});
                normalizeDraftPayload(payload, presetId, industryDomain, defaultTitle, docAccumulator.toString(), requirements.constrained());
                SurveyFields.normalize(payload,requirements,objectMapper);
                draftPayload = payload;
                break;
            } catch (BizException mismatch) {
                if (attempt != 0 || !requirements.constrained()) throw mismatch;
                if (emitter != null) emitter.emit("stage", Map.of("stage","GENERATING","retry",true,"label","填写项与原要求不符，正在重新生成"));
                llmResp = llmClient.chatForExtraction(preferredModel, systemPrompt, userPrompt +
                        "\n上次校验未通过：" + mismatch.getMessage() + "。请按原始要求重新输出完整 JSON，保持题目和字段一一对应。");
                totalTokens += llmResp.totalTokens();
            }
        }
        String capturedReasoning = Objects.toString(llmResp.reasoningContent(),"").trim();

        if (emitter != null) {
            emitter.emit("stage", Map.of(
                    "stage", "PERSISTING",
                    "label", "校验 SpEL 规则并写入草稿库"
            ));
        }

        boolean llmUsed = false;
        String usedModel = "deterministic-fallback";
        String llmError = null;
        String reasoningContent = "";
        String reasoningSummary = "";

        if (draftPayload != null) {
            llmUsed = true;
            usedModel = llmResp.model();
            if (!capturedReasoning.isBlank()) {
                reasoningContent = trimToMax(capturedReasoning, 8000);
                reasoningSummary = trimToMax(capturedReasoning, 600);
            }
        } else if (llmResp.success()) {
            llmError = "大模型返回内容未包含有效的图元本体结构化 JSON（可能思考过长导致正文被截断），已自动降级为结构化兜底模板";
            log.warn("[Baize Extraction] LLM JSON parse/validation failed. model={}, contentLen={}",
                    llmResp.model(), llmResp.content() != null ? llmResp.content().length() : 0);
        } else {
            llmError = llmResp.errorMessage();
            log.warn("[Baize Extraction] LLM call failed, using fallback. error={}", llmError);
        }

        if (draftPayload == null) {
            if (requirements.constrained()) {
                throw new BizException(ErrorCode.MODEL_UNAVAILABLE,"模型暂时无法按要求生成表单，未保存草稿，请稍后重试");
            }
            draftPayload = buildDeterministicFallbackPayload(presetId, industryDomain, defaultTitle, docAccumulator.toString());
        }

        // Only user uploads may supply rows. Never import examples generated by the model.
        for (String key : List.of("hostedInstances","hostedSheets","_hostedImport","_publishSelection")) draftPayload.remove(key);
        if (!sheets.isEmpty()) draftPayload.put("hostedSheets",sheets);
        if (!uploadedRows.isEmpty()) {
            draftPayload.put("hostedInstances", uploadedRows);
        }

        Map<String, Object> extractMeta = new LinkedHashMap<>();
        if(Boolean.TRUE.equals(draftPayload.remove("_ruleFallback"))) {
            extractMeta.put("ruleFallback",true);
            extractMeta.put("llmError","模型未返回有效规则，表达式为示例模板，请核对后再发布");
        }
        if (requirements.constrained()) extractMeta.put("formRequirements",requirements);
        extractMeta.put("llmUsed", llmUsed);
        extractMeta.put("model", usedModel);
        extractMeta.put("elapsedMs", System.currentTimeMillis() - startMs);
        extractMeta.put("totalTokens", totalTokens);
        if (llmError != null) {
            extractMeta.put("llmError", llmError);
        }
        if (!reasoningContent.isBlank()) {
            extractMeta.put("reasoningContent", reasoningContent);
            extractMeta.put("reasoningSummary", reasoningSummary);
        }
        draftPayload.put("_extractMeta", extractMeta);

        String draftCode = "DRAFT-" + industryDomain + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        String finalTitle = strOr(draftPayload.get("draftTitle"), defaultTitle);

        jdbcTemplate.update(
                """
                INSERT INTO extraction_draft (
                    draft_code, draft_title, industry_domain, source_materials, draft_payload, impact_scan_result, status, created_by
                ) VALUES (?, ?, ?, ?::jsonb, ?::jsonb, '{}'::jsonb, 'DRAFT', ?)
                """,
                draftCode, finalTitle, industryDomain, toJson(sourceMaterialRecords), toJson(draftPayload), ctx.getUserCode()
        );

        auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "EXTRACTION_DRAFT:" + draftCode,
                String.format("%s 在萃取工作台生成五合一草稿 [%s]（模型：%s，耗时：%dms）",
                        ctx.getDisplayName(), draftCode, usedModel, System.currentTimeMillis() - startMs),
                List.of(),
                Map.of("draftCode", draftCode, "llmUsed", llmUsed, "model", usedModel, "materialCount", sourceMaterialRecords.size())
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("draftCode", draftCode);
        result.put("draftTitle", finalTitle);
        result.put("industryDomain", industryDomain);
        result.put("industryDomainName", domainInfo.domainName());
        result.put("status", "DRAFT");
        result.put("sourceMaterials", sourceMaterialRecords);
        result.put("draftPayload", draftPayload);
        result.put("llmUsed", llmUsed);
        result.put("model", usedModel);
        result.put("totalTokens", totalTokens);
        result.put("elapsedMs", System.currentTimeMillis() - startMs);
        result.put("llmError", llmError);
        result.put("reasoningContent", reasoningContent);
        result.put("reasoningSummary", reasoningSummary);
        if (emitter != null) {
            emitter.emit("done", result);
        }
        return result;
    }

    public List<Map<String, Object>> listDrafts(String industryDomainFilter, UserContext ctx) {
        boolean hasFilter = industryDomainFilter != null && !industryDomainFilter.isBlank()
                && !"ALL".equalsIgnoreCase(industryDomainFilter.trim());
        String sql = """
                SELECT e.draft_code, e.draft_title, e.industry_domain,
                       COALESCE(d.domain_name, e.industry_domain) AS industry_domain_name,
                       e.source_materials::text AS source_materials,
                       e.draft_payload::text AS draft_payload,
                       e.impact_scan_result::text AS impact_scan_result,
                       e.status, e.created_by, e.published_by, e.created_at, e.published_at
                FROM extraction_draft e
                LEFT JOIN sys_industry_domain d ON d.domain_code = e.industry_domain
                WHERE e.created_by = ?
                """ + (hasFilter ? " AND e.industry_domain = ? " : "") + """
                ORDER BY e.id DESC
                LIMIT 100
                """;
        Object[] args = hasFilter ? new Object[]{ctx.getUserCode(), industryDomainFilter.trim().toUpperCase(Locale.ROOT)} : new Object[]{ctx.getUserCode()};
        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("draftCode", rs.getString("draft_code"));
                    row.put("draftTitle", rs.getString("draft_title"));
                    row.put("industryDomain", rs.getString("industry_domain"));
                    row.put("industryDomainName", rs.getString("industry_domain_name"));
                    row.put("sourceMaterials", parseAny(rs.getString("source_materials"), List.of()));
                    row.put("draftPayload", parseAny(rs.getString("draft_payload"), Map.of()));
                    row.put("impactScanResult", parseAny(rs.getString("impact_scan_result"), Map.of()));
                    row.put("status", rs.getString("status"));
                    row.put("createdBy", rs.getString("created_by"));
                    row.put("publishedBy", rs.getString("published_by"));
                    row.put("createdAt", rs.getObject("created_at") != null ? rs.getObject("created_at").toString() : null);
                    row.put("publishedAt", rs.getObject("published_at") != null ? rs.getObject("published_at").toString() : null);
                    return row;
                },
                args
        );
    }

    @Transactional
    public Map<String, Object> updateDraft(String draftCode, Map<String, Object> body, UserContext ctx) {
        Map<String, Object> existing = loadDraftOrThrow(draftCode, ctx);
        String title = strOr(body.get("draftTitle"), String.valueOf(existing.get("draftTitle")));
        var previous = objectMapper.valueToTree(existing.get("draftPayload"));
        var payload = objectMapper.valueToTree(body.getOrDefault("draftPayload",existing.get("draftPayload")));
        if (!(payload instanceof com.fasterxml.jackson.databind.node.ObjectNode updated)) {
            throw new BizException(ErrorCode.BAD_REQUEST,"草稿格式错误");
        }
        // The editable JSON cannot erase or weaken the original request.
        if (previous.has("_extractMeta")) updated.set("_extractMeta",previous.get("_extractMeta"));
        else updated.remove("_extractMeta");
        for (String key : List.of("hostedInstances","hostedSheets","_hostedImport")) {
            if(previous.has(key)) updated.set(key,previous.get(key)); else updated.remove(key);
        }
        verifyFormRequirements(updated);

        jdbcTemplate.update(
                """
                UPDATE extraction_draft
                SET draft_title = ?, draft_payload = ?::jsonb, status = CASE WHEN status = 'PUBLISHED' THEN 'PUBLISHED' ELSE 'REVIEWED' END
                WHERE draft_code = ?
                """,
                title, toJson(payload), draftCode
        );
        return loadDraftOrThrow(draftCode, ctx);
    }

    private void verifyFormRequirements(JsonNode payload) {
        var saved=payload.path("_extractMeta").path("formRequirements");
        if (saved.isObject()) SurveyFields.verify(payload,objectMapper.convertValue(saved,FormRequirements.class),objectMapper);
    }

    @Transactional
    public Map<String, Object> deleteDraft(String draftCode, UserContext ctx) {
        int deleted = jdbcTemplate.update("DELETE FROM extraction_draft WHERE draft_code = ? AND created_by = ?", draftCode, ctx.getUserCode());
        if (deleted == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到萃取草稿: " + draftCode);
        }
        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "EXTRACTION_DRAFT:" + draftCode,
                String.format("%s 删除萃取草稿 [%s]", ctx.getDisplayName(), draftCode),
                List.of(), Map.of("draftCode", draftCode)
        );
        return Map.of("deleted", true, "draftCode", draftCode, "traceId", traceId);
    }

    /**
     * 真 10ms 新规影响面扫描：用 SpelRuleEngine 扫描全部在途工单。
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> runImpactScan(String draftCode, String overrideSpel, UserContext ctx) {
        Map<String, Object> draft = loadDraftOrThrow(draftCode, ctx);
        String domain = String.valueOf(draft.get("industryDomain"));
        Map<String, Object> payload = draft.get("draftPayload") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        Map<String, Object> rule = payload.get("rule") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();

        String spel = (overrideSpel != null && !overrideSpel.isBlank())
                ? overrideSpel.trim()
                : strOr(rule.get("spelExpression"), defaultSpelForDomain("custom", domain));

        Map<String, Object> scanResult = spelRuleEngine.scanOpenIncidents(spel, domain, ctx);
        jdbcTemplate.update(
                "UPDATE extraction_draft SET impact_scan_result = ?::jsonb WHERE draft_code = ?",
                toJson(scanResult), draftCode
        );
        return scanResult;
    }

    @Transactional
    public Map<String, Object> publishDraft(String draftCode, UserContext ctx) {
        return publishDraft(draftCode, null, ctx);
    }

    /**
     * 单一数据库事务：按用户勾选清单把五合一萃取草稿选择性写入线上本体/关系/Action 表单/规章/沙盘/知识库与轻托管实例表。
     * 默认保留本体的全部字段，沙盘仅在明确勾选时发布。
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> publishDraft(String draftCode, Map<String, Object> selection, UserContext ctx) {
        Map<String, Object> draft = loadDraftOrThrow(draftCode, ctx);
        String domain = String.valueOf(draft.get("industryDomain"));
        Map<String, Object> payload = draft.get("draftPayload") instanceof Map<?, ?> m
                ? new LinkedHashMap<>((Map<String, Object>) m) : new LinkedHashMap<>();

        var metadata = objectMapper.valueToTree(payload).path("_extractMeta");
        boolean fallback = metadata.path("llmUsed").isBoolean() && !metadata.path("llmUsed").asBoolean()
                || metadata.path("ruleFallback").asBoolean() || "deterministic-fallback".equals(metadata.path("model").asText());
        if (fallback && (selection == null || !Boolean.TRUE.equals(selection.get("fallbackReviewed")))) {
            throw new BizException(ErrorCode.BAD_REQUEST,"这是降级模板，须人工核对原文和勾选内容，确认后才能发布");
        }
        verifyFormRequirements(objectMapper.valueToTree(payload));
        boolean hasExplicitSelection = selection != null && !selection.isEmpty();
        Set<String> selectedObjectTypes = hasExplicitSelection && selection.containsKey("objectTypeCodes")
                ? toUpperOrRawSet(selection.get("objectTypeCodes"), false) : null;
        Set<String> selectedLinks = hasExplicitSelection && selection.containsKey("linkCodes")
                ? toUpperOrRawSet(selection.get("linkCodes"), false) : null;
        Set<String> selectedActions = hasExplicitSelection && selection.containsKey("actionCodes")
                ? toUpperOrRawSet(selection.get("actionCodes"), true) : null;
        boolean includeRule = !hasExplicitSelection || !selection.containsKey("includeRule")
                || Boolean.TRUE.equals(selection.get("includeRule"));
        boolean includeSimulation = hasExplicitSelection && Boolean.TRUE.equals(selection.get("includeSimulation"));
        Map<?, ?> excludedFields = hasExplicitSelection && selection.get("excludedFieldKeysByType") instanceof Map<?, ?> fields
                ? fields : Map.of();
        boolean includeHostedInstances = !hasExplicitSelection || !selection.containsKey("includeHostedInstances")
                || Boolean.TRUE.equals(selection.get("includeHostedInstances"));

        int publishedTypes = 0;
        int publishedLinks = 0;
        int publishedActions = 0;
        int publishedRules = 0;
        int publishedSims = 0;
        int publishedInstances = 0;

        // 1. 发布图元本体对象 (onto_object_type)
        Set<String> publishedTypeCodes = new HashSet<>();
        if (payload.get("objectTypes") instanceof List<?> types) {
            for (Object item : types) {
                if (item instanceof Map<?, ?> raw) {
                    Map<String, Object> t = new LinkedHashMap<>((Map<String, Object>) raw);
                    String tc = strOr(t.get("typeCode"), "");
                    if (!tc.isBlank() && (selectedObjectTypes == null || selectedObjectTypes.contains(tc))) {
                        if (Set.of("Incident","Asset","LeaveRequest","WorkOrder").contains(tc))
                            throw new BizException(ErrorCode.BAD_REQUEST,"请取消勾选系统本体 "+tc+"，使用独立类型编码");
                        t.put("typeCode", tc);
                        t.putIfAbsent("typeName", tc);
                        t.putIfAbsent("industryDomain", domain);
                        t.putIfAbsent("adapterMode", "HOSTED_LEDGER");
                        filterObjectFields(t, toUpperOrRawSet(excludedFields.get(tc), false));
                        ontologyKernelService.upsertObjectType(t, ctx);
                        publishedTypeCodes.add(tc);
                        publishedTypes++;
                    }
                }
            }
        }

        // 2. 发布显式本体关系 (onto_link_type) - 仅发布已勾选且源/目标本体均存在的关系
        if (payload.get("linkTypes") instanceof List<?> links) {
            Set<String> existingTypes = new HashSet<>(publishedTypeCodes);
            jdbcTemplate.query("SELECT type_code FROM onto_object_type", rs -> {
                existingTypes.add(rs.getString("type_code"));
            });
            for (Object item : links) {
                if (item instanceof Map<?, ?> raw) {
                    Map<String, Object> l = new LinkedHashMap<>((Map<String, Object>) raw);
                    String linkCode = strOr(l.get("linkCode"), "");
                    String src = strOr(l.get("sourceObjectType"), "");
                    String tgt = strOr(l.get("targetObjectType"), "");
                    if (!linkCode.isBlank()
                            && (selectedLinks == null || selectedLinks.contains(linkCode))
                            && existingTypes.contains(src)
                            && existingTypes.contains(tgt)) {
                        String card = strOr(l.get("cardinality"), "MANY_TO_ONE");
                        if (!Set.of("ONE_TO_ONE", "MANY_TO_ONE", "ONE_TO_MANY", "MANY_TO_MANY").contains(card)) {
                            l.put("cardinality", "MANY_TO_ONE");
                        }
                        ontologyKernelService.upsertLinkType(l, ctx);
                        publishedLinks++;
                    }
                }
            }
        }

        // 3. 发布 Action 动态表单定义 (action_definition)
        if (payload.get("actions") instanceof List<?> actions) {
            for (Object item : actions) {
                if (item instanceof Map<?, ?> raw) {
                    Map<String, Object> a = new LinkedHashMap<>((Map<String, Object>) raw);
                    String actionCode = strOr(a.get("actionCode"), "").toUpperCase(Locale.ROOT);
                    if (!actionCode.isBlank() && (selectedActions == null || selectedActions.contains(actionCode))) {
                        if (Set.of("ACTION_DISPATCH_WORKORDER","ACTION_REPAIR_FEEDBACK","ACTION_OA_LEAVE").contains(actionCode))
                            throw new BizException(ErrorCode.BAD_REQUEST,"系统动作只能关联，不能覆盖。请取消勾选 "+actionCode);
                        a.put("actionCode", actionCode);
                        a.putIfAbsent("actionName", actionCode);
                        if (strOr(a.get("targetObjectType"),"").isBlank() && publishedTypeCodes.size()!=1)
                            throw new BizException(ErrorCode.BAD_REQUEST,"请明确动作 "+actionCode+" 的目标本体");
                        a.putIfAbsent("targetObjectType", publishedTypeCodes.stream().findFirst().orElse(""));
                        if (payload.get("rule") instanceof Map<?,?> rule && a.get("boundRuleCodes") instanceof List<?> codes) {
                            String binding=strOr(rule.get("boundActionCode"),"");
                            String rc=strOr(rule.get("ruleCode"),"");
                            if(!includeRule || !actionCode.equalsIgnoreCase(binding))
                                a.put("boundRuleCodes",codes.stream().filter(c->!rc.equalsIgnoreCase(String.valueOf(c))).toList());
                        }
                        a.putIfAbsent("adapterMode", "HOSTED_LEDGER");
                        ontologyKernelService.upsertActionDefinition(actionCode, a, ctx);
                        publishedActions++;
                    }
                }
            }
        }

        // 4. 发布强制规章 RULES + 知识库红头文件切片
        String publishedRuleCode = null;
        if (includeRule && payload.get("rule") instanceof Map<?, ?> rawRule && !rawRule.isEmpty()) {
            Map<String, Object> r = (Map<String, Object>) rawRule;
            String rc = strOr(r.get("ruleCode"), "RULE-" + domain + "-01").toUpperCase(Locale.ROOT);
            if (!rc.matches("[A-Z0-9_-]{1,57}")) throw new BizException(ErrorCode.BAD_REQUEST,"规则编码请使用不超过 57 位的大写字母、数字、横线或下划线");
            String action = strOr(r.get("boundActionCode"),"").toUpperCase(Locale.ROOT);
            var targets=jdbcTemplate.queryForList("""
                SELECT a.target_object_type FROM action_definition a JOIN onto_object_type t ON t.type_code=a.target_object_type
                WHERE a.action_code=? AND a.status='ACTIVE' AND t.status='ACTIVE' AND t.industry_domain IN (?, 'GENERAL')
                """,String.class,action,domain);
            if(targets.isEmpty()) throw new BizException(ErrorCode.BAD_REQUEST,"请绑定当前行业已启用或本次勾选的动作："+action);
            String target=targets.get(0);
            String level=strOr(r.get("enforcementLevel"),"HARD_BLOCK");
            if(!Set.of("HARD_BLOCK","WARN_CONFIRM").contains(level)) throw new BizException(ErrorCode.BAD_REQUEST,"规章执行等级无效");
            int expected=selection!=null && selection.get("expectedRuleVersion") instanceof Number v?v.intValue():0;
            jdbcTemplate.queryForList("SELECT pg_advisory_xact_lock(hashtext(?))","rule:"+rc);
            var current=jdbcTemplate.queryForList("SELECT rule_version FROM rule_definition WHERE rule_code=? FOR UPDATE",Integer.class,rc);
            if(expected!=(current.isEmpty()?0:current.get(0))) throw new BizException(ErrorCode.CONFLICT,"规则版本已变化，请重新核对后发布");
            String spel = strOr(r.get("spelExpression"), "");
            if ("TRANSIT".equals(domain) && "ACTION_DISPATCH_WORKORDER".equals(action)
                    && (spel.contains("socPct") || spel.contains("soc_pct") || spel.contains("socOrPressure")))
                throw new BizException(ErrorCode.BAD_REQUEST,"派单电量请使用 #form.backupVehicleSoc，数值单位为百分比");
            SpelRuleEngine.SyntaxCheckResult check = spelRuleEngine.validateSyntax(spel);
            if (!check.valid()) {
                throw new BizException(ErrorCode.BAD_REQUEST, "发布阻断：" + check.message());
            }
            DomainInfo domainInfo = resolveIndustryDomain(domain);
            String defaultKbId = "WATER".equalsIgnoreCase(domain) ? "KB_WATER_OPS"
                    : "TRANSIT".equalsIgnoreCase(domain) ? "KB_BUS_SAFE"
                    : "KB_" + domain;
            String kbId = strOr(r.get("kbId"), defaultKbId);
            if (!"TRANSIT".equals(domain) && "KB_BUS_SAFE".equals(kbId)) kbId=defaultKbId;
            if(!jdbcTemplate.queryForList("SELECT kb_id FROM kb_space WHERE kb_id=? AND industry_domain NOT IN (?, 'GENERAL')",String.class,kbId,domain).isEmpty())
                throw new BizException(ErrorCode.BAD_REQUEST,"规章知识库所属行业与草稿不一致");
            String docRef = strOr(r.get("docRefNo"), "萃取发布文号〔2026〕");
            String origText = strOr(r.get("originalText"), String.valueOf(draft.get("draftTitle")));
            String ruleName = strOr(r.get("ruleName"), rc);
            jdbcTemplate.update(
                    """
                    INSERT INTO rule_definition (
                        rule_code, rule_name, kb_id, doc_ref_no, original_text,
                        spel_expression, enforcement_level, bound_action_code, violation_message, status,
                        industry_domain,target_object_type,source_chunk_code,updated_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?)
                    ON CONFLICT (rule_code) DO UPDATE SET
                        rule_name = EXCLUDED.rule_name, kb_id=EXCLUDED.kb_id, doc_ref_no=EXCLUDED.doc_ref_no,
                        industry_domain=EXCLUDED.industry_domain, target_object_type=EXCLUDED.target_object_type,
                        source_chunk_code=EXCLUDED.source_chunk_code, updated_by=EXCLUDED.updated_by,
                        enforcement_level=EXCLUDED.enforcement_level, status='ACTIVE',
                        original_text = EXCLUDED.original_text,
                        spel_expression = EXCLUDED.spel_expression,
                        bound_action_code = EXCLUDED.bound_action_code,
                        violation_message = EXCLUDED.violation_message,
                        updated_at = NOW()
                    """,
                    rc, ruleName, kbId, docRef, origText, spel,level,action,
                    strOr(r.get("violationMessage"),"触发红线 ["+rc+"]："+ruleName),
                    domain,target,"KB-EXT-"+rc,ctx.getUserCode()
            );
            publishedRuleCode = rc;
            publishedRules++;

            String kbDisplayName = domainInfo.domainName() + "合规规章库";
            String kbScene = "适用场景：" + ruleName + "、" + domainInfo.domainName() + " 业务应急合规校验";
            jdbcTemplate.update(
                    """
                    INSERT INTO kb_space (
                        kb_id, kb_name, industry_domain, doc_type, scene_description, security_level, status, created_by
                    ) VALUES (?, ?, ?, 'RULES', ?, 'INTERNAL', 'ACTIVE', ?)
                    ON CONFLICT (kb_id) DO NOTHING
                    """,
                    kbId, kbDisplayName, domain, kbScene, ctx.getUserCode()
            );

            jdbcTemplate.update(
                    """
                    INSERT INTO kb_document_chunk (
                        chunk_code, kb_id, kb_name, doc_type, scene_description, doc_title, doc_ref_no, content, security_level
                    ) VALUES (?, ?, ?, 'RULES', ?, ?, ?, ?, 'INTERNAL')
                    ON CONFLICT (chunk_code) DO UPDATE SET
                        doc_title=EXCLUDED.doc_title, doc_ref_no=EXCLUDED.doc_ref_no, status='ACTIVE',
                        kb_id=EXCLUDED.kb_id, kb_name=EXCLUDED.kb_name, scene_description=EXCLUDED.scene_description,
                        content=EXCLUDED.content, updated_at=NOW()
                    """,
                    "KB-EXT-" + rc,
                    kbId,
                    kbDisplayName,
                    kbScene,
                    ruleName, docRef, origText
            );
        }

        // 5. 发布零代码双方案沙盘策略
        if (includeSimulation && payload.get("simulation") instanceof Map<?, ?> rawSim && !rawSim.isEmpty()) {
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

        if (includeHostedInstances && payload.get("hostedInstances") instanceof List<?> rows && !rows.isEmpty()) {
            if (payload.containsKey("_hostedImport"))
                throw new BizException(ErrorCode.CONFLICT,"该草稿的台账已入库，请取消勾选台账，避免重复写入");
            var importer = new HostedSheetImporter(jdbcTemplate,objectMapper,ontologyKernelService);
            publishedInstances = importer.publish(payload, selection, publishedTypeCodes, domain, ctx);
            payload.put("_hostedImport",Map.of("count",publishedInstances,"operator",ctx.getUserCode()));
        }

        int totalPublished = publishedTypes + publishedLinks + publishedActions + publishedRules + publishedSims + publishedInstances;
        if (hasExplicitSelection && totalPublished == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请至少勾选一项需要发布的萃取内容");
        }

        // 7. 记录本次勾选快照并标记草稿为已发布
        if (hasExplicitSelection || publishedInstances>0) {
            payload.put("_publishSelection", selection);
            jdbcTemplate.update(
                    """
                    UPDATE extraction_draft
                    SET draft_payload = ?::jsonb, status = 'PUBLISHED', published_by = ?, published_at = NOW()
                    WHERE draft_code = ?
                    """,
                    toJson(payload), ctx.getUserCode(), draftCode
            );
        } else {
            jdbcTemplate.update(
                    """
                    UPDATE extraction_draft
                    SET status = 'PUBLISHED', published_by = ?, published_at = NOW()
                    WHERE draft_code = ?
                    """,
                    ctx.getUserCode(), draftCode
            );
        }

        String traceId = auditLogService.recordAllowed(
                ctx, "CONFIG_PUBLISH", "EXTRACTION_PUBLISH:" + draftCode,
                String.format("%s 核对签发萃取草稿 [%s]：元本体 %d / 关系 %d / Action 表单 %d / 规章 %d / 沙盘 %d / 轻托管实例 %d",
                        ctx.getDisplayName(), draftCode, publishedTypes, publishedLinks, publishedActions, publishedRules, publishedSims, publishedInstances),
                publishedRuleCode != null ? List.of(publishedRuleCode) : List.of(),
                Map.of("draftCode", draftCode, "fallbackReviewed", fallback, "types", publishedTypes, "links", publishedLinks,
                        "actions", publishedActions, "rules", publishedRules, "sims", publishedSims, "instances", publishedInstances)
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("draftCode", draftCode);
        result.put("status", "PUBLISHED");
        result.put("publishedTypes", publishedTypes);
        result.put("publishedLinks", publishedLinks);
        result.put("publishedActions", publishedActions);
        result.put("publishedRules", publishedRules);
        result.put("publishedSims", publishedSims);
        result.put("publishedInstances", publishedInstances);
        result.put("traceId", traceId);
        return result;
    }

    // 只替换发布副本的字段列表，保留草稿中的完整定义，方便重新勾选。
    private void filterObjectFields(Map<String, Object> type, Set<String> excluded) {
        if (excluded.isEmpty() || !(type.get("fieldSchema") instanceof List<?> fields)) return;
        var selected = fields.stream().filter(item -> {
            if (!(item instanceof Map<?, ?> field)) return true;
            String key = strOr(field.get("key"), strOr(field.get("name"), strOr(field.get("label"), "")));
            return !excluded.contains(key);
        }).toList();
        if (selected.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "本体「" + type.get("typeName") + "」请至少选择一个字段，或取消发布该本体");
        }
        type.put("fieldSchema", selected);
    }

    private OpenAiCompatibleLlmClient.LlmResponse invokeExtractionLlm(
            String model, String systemPrompt, String userPrompt, StreamEventEmitter emitter) {
        if (emitter != null) {
            final boolean[] contentStarted = {false};
            return llmClient.chatForExtractionStream(
                    model,
                    systemPrompt,
                    userPrompt,
                    rDelta -> emitter.emit("reasoning", Map.of("delta", rDelta)),
                    cDelta -> {
                        if (!contentStarted[0]) {
                            contentStarted[0] = true;
                            emitter.emit("stage", Map.of(
                                    "stage", "GENERATING",
                                    "label", "正在生成五合一结构化 JSON"
                            ));
                        }
                        emitter.emit("content", Map.of("delta", cDelta));
                    }
            );
        }
        return llmClient.chatForExtraction(model, systemPrompt, userPrompt);
    }

    /**
     * 严格校验萃取结果 JSON：仅当解析出的对象包含非空 objectTypes（且至少含一个合法 typeCode）时才视为有效草稿，
     * 防止从思考过程中误截零碎 JSON 片段（如 {"expr":"2","unit":"人"}）导致静默兜底成 BizEntity。
     */
    private Optional<JsonNode> extractValidDraftJson(OpenAiCompatibleLlmClient.LlmResponse llmResp) {
        if (llmResp == null || !llmResp.success()) {
            return Optional.empty();
        }
        Optional<JsonNode> fromContent = llmClient.parseJsonContent(llmResp.content());
        if (fromContent.isPresent() && isValidExtractionDraftJson(fromContent.get())) {
            return fromContent;
        }
        if (llmResp.reasoningContent() != null && !llmResp.reasoningContent().isBlank()) {
            Optional<JsonNode> fromReasoning = llmClient.parseJsonContent(llmResp.reasoningContent());
            if (fromReasoning.isPresent() && isValidExtractionDraftJson(fromReasoning.get())) {
                return fromReasoning;
            }
        }
        return Optional.empty();
    }

    private boolean isValidExtractionDraftJson(JsonNode node) {
        if (node == null || !node.isObject()) {
            return false;
        }
        JsonNode objectTypes = node.path("objectTypes");
        if (!objectTypes.isArray() || objectTypes.isEmpty()) {
            return false;
        }
        for (JsonNode ot : objectTypes) {
            if (ot != null && ot.isObject()) {
                String typeCode = ot.path("typeCode").asText("").trim();
                if (!typeCode.isBlank()) {
                    return true;
                }
            }
        }
        return false;
    }

    private String buildExtractionSystemPrompt(String industryDomain) {
        return """
                你是「白泽」业务协同平台的萃取引擎。
                【思考规范（必须严格遵守）】
                1. 思考过程必须全程使用简体中文，严禁出现英文句子或中英夹杂的思维链。
                2. 思考过程必须极简，严格控制在 300 字以内，用 3~5 条简短中文要点（格式如「• 识别实体：…」「• 核心字段：…」「• 合规红线：…」「• 表单与沙盘：…」）直接给出结论。
                3. 严禁在思考过程中反复犹豫、罗列弃用方案或试写 JSON 片段。
                【输出规范】
                正文直接输出一个完整、合法且紧扣上传素材的 JSON 对象（不要输出 Markdown 代码块标记，不要输出 JSON 以外的任何文字）。
                要求：objectTypes 含 1~2 个紧扣真实素材的核心图元本体（typeCode 大驼峰，fieldSchema 按实际需求定义字段）；linkTypes 含 1 条本体关系（目标可为本草稿本体或 Incident/Asset）；actions 含 1~2 个 Action 动态表单（actionCode 以 ACTION_ 开头大写）。rule.spelExpression 必须是合法 Spring SpEL 布尔表达式（仅用 #incident/#form/#row，禁用 T(...)）；simulation.strategyConfig.plans 含 PLAN_A 与 PLAN_B 两个量化对比方案，bindAction 指向 actions[0].actionCode。
                formSchema.fields 只列用户需要亲自填写的字段，严格遵守指定的数量，一项就只生成一项，绝不凑字段。编号不是必备输入项。
                用户决定题目、顺序、控件类型和必填性，用户指定的题目必须逐字保留。不要自作主张添加任何用户未要求的输入项，包括系统字段、评分、备注。一个输入框可回答多个方面，不能擅自拆题。
                下发给员工填写的表单使用 HOSTED_LEDGER、formSchema.collectionOnly=true。开放式意见用 textarea，枚举题给出 options。规章只校验实际填写项。用户明确要求自己填写的字段不得改为自动生成。
                系统可自动生成的字段仅限下发批次编号 targetCode、下发周次 surveyWeek，需要时在 formSchema.autoFields 数组列出对应英文名，不能再放进 fields。其余字段不得宣称自动填写。
                JSON 键结构：
                {"draftTitle":"15字内标题","summary":"40字内摘要","objectTypes":[{"typeCode":"EntityCode","typeName":"中文名","industryDomain":"%s","adapterMode":"HOSTED_LEDGER","sceneDescription":"适用场景","aliases":["别名1","别名2"],"fieldSchema":[{"key":"code","label":"编号","type":"string","required":true,"searchable":true,"unit":""}]}],"linkTypes":[{"linkCode":"LINK_X","linkName":"关系名","sourceObjectType":"EntityCode","targetObjectType":"Incident","cardinality":"ONE_TO_MANY","joinRule":{"sourceField":"code","targetField":"assetCode","scope":"SAME_DEPOT"},"semanticDesc":"说明"}],"actions":[{"actionCode":"ACTION_X","actionName":"动作表单名","targetObjectType":"EntityCode","adapterMode":"HOSTED_LEDGER","sceneDescription":"场景","triggerIntents":["触发词1","触发词2"],"formSchema":{"fields":[{"name":"answer","label":"用户指定的题目原文","type":"string","required":true,"defaultValue":""}]},"boundRuleCodes":["RULE-X-01"],"processRuleConfig":{"greenChannelEnabled":false,"parallelSpareLock":true,"abRoleTransfer":true},"sodForbiddenRoles":["GROUP_SUPERVISOR"]}],"rule":{"ruleCode":"RULE-X-01","ruleName":"红线简称","kbId":"KB_BUS_SAFE","docRefNo":"来源文号","originalText":"原文条款","spelExpression":"#form.answer == null","enforcementLevel":"HARD_BLOCK","boundActionCode":"ACTION_X","violationMessage":"拦截提示"},"simulation":{"simCode":"SIM_X","simName":"双方案沙盘名","industryDomain":"%s","triggerObjectType":"EntityCode","summary":"方案对比结论","strategyConfig":{"simCode":"SIM_X","triggerObject":"EntityCode","plans":[{"planId":"PLAN_A","title":"方案A","metrics":[{"label":"影响","expr":"0","unit":"人"},{"label":"成本","expr":"300","unit":"元"}],"checkRules":["RULE-X-01"],"bindAction":"ACTION_X"},{"planId":"PLAN_B","title":"方案B","metrics":[{"label":"影响","expr":"50","unit":"人"},{"label":"成本","expr":"0","unit":"元"}],"checkRules":[],"bindAction":"ACTION_X"}]}},"experience":{"experienceTitle":"经验标题","experienceContent":"排障步骤","savedMinutes":60}}
                """.formatted(industryDomain, industryDomain);
    }

    /**
     * 规范化大模型输出，保证图元本体、关系、Action 表单、SpEL 规则与双方案沙盘结构完整可渲染、可发布。
     */
    @SuppressWarnings("unchecked")
    private void normalizeDraftPayload(
            Map<String, Object> payload, String presetId, String domain, String fallbackTitle, String docText, boolean requestedForm) {
        if (strOr(payload.get("draftTitle"), "").isBlank()) {
            payload.put("draftTitle", fallbackTitle);
        }

        // 1. objectTypes
        List<Map<String, Object>> objectTypes = new ArrayList<>();
        if (payload.get("objectTypes") instanceof List<?> rawList) {
            for (Object item : rawList) {
                if (item instanceof Map<?, ?> m) {
                    Map<String, Object> ot = new LinkedHashMap<>((Map<String, Object>) m);
                    String tc = strOr(ot.get("typeCode"), "");
                    if (!tc.isBlank()) {
                        ot.put("typeCode", tc);
                        ot.putIfAbsent("typeName", tc);
                        ot.put("industryDomain", strOr(ot.get("industryDomain"), domain));
                        ot.put("adapterMode", strOr(ot.get("adapterMode"), "HOSTED_LEDGER"));
                        ot.putIfAbsent("sceneDescription", "围绕「" + ot.get("typeName") + "」的台账查询与业务协同");
                        if (!(ot.get("aliases") instanceof List<?>)) {
                            ot.put("aliases", List.of(String.valueOf(ot.get("typeName"))));
                        }
                        if (!(ot.get("fieldSchema") instanceof List<?> fs) || fs.isEmpty()) {
                            ot.put("fieldSchema", List.of(
                                    Map.of("key", "assetCode", "label", "对象编号", "type", "string", "required", true, "searchable", true),
                                    Map.of("key", "summary", "label", "业务描述", "type", "string", "required", true, "searchable", true)
                            ));
                        }
                        objectTypes.add(ot);
                    }
                }
            }
        }
        if (objectTypes.isEmpty()) {
            objectTypes.add(new LinkedHashMap<>(Map.of(
                    "typeCode", "WATER".equalsIgnoreCase(domain) ? "WaterPump" : "BizEntity",
                    "typeName", "WATER".equalsIgnoreCase(domain) ? "加压泵站机组" : "业务核心实体",
                    "industryDomain", domain,
                    "adapterMode", "HOSTED_LEDGER",
                    "sceneDescription", "由上传素材自动萃取的核心业务图元本体",
                    "aliases", List.of("台账对象", "业务实体"),
                    "fieldSchema", List.of(
                            Map.of("key", "entityCode", "label", "实体编号", "type", "string", "required", true, "searchable", true),
                            Map.of("key", "status", "label", "状态", "type", "string", "required", true, "searchable", true)
                    )
            )));
        }
        payload.put("objectTypes", objectTypes);
        String primaryTypeCode = strOr(objectTypes.get(0).get("typeCode"), "Incident");

        // 2. linkTypes
        if (!(payload.get("linkTypes") instanceof List<?>)) {
            payload.put("linkTypes", List.of());
        }

        // 3. rule 校验
        Map<String, Object> ruleMap = payload.get("rule") instanceof Map<?, ?> m
                ? new LinkedHashMap<>((Map<String, Object>) m) : new LinkedHashMap<>();
        String ruleCode = strOr(ruleMap.get("ruleCode"), "RULE-" + domain + "-01");
        ruleMap.put("ruleCode", ruleCode);
        ruleMap.putIfAbsent("ruleName", strOr(payload.get("draftTitle"), "业务合规校验红线"));
        ruleMap.putIfAbsent("kbId", switch(domain) {
            case "WATER" -> "KB_WATER_OPS";
            case "TRANSIT" -> "KB_BUS_SAFE";
            default -> "KB_"+domain;
        });
        ruleMap.putIfAbsent("docRefNo", "萃取规章〔2026〕");
        ruleMap.putIfAbsent("originalText", docText.isBlank() ? String.valueOf(ruleMap.get("ruleName")) : trimToMax(docText, 400));
        ruleMap.putIfAbsent("enforcementLevel", "HARD_BLOCK");
        String expr = strOr(ruleMap.get("spelExpression"), "");
        if (requestedForm && expr.isBlank()) {
            ruleMap.put("spelExpression","false");
        } else if (expr.isBlank() || !spelRuleEngine.validateSyntax(expr).valid()) {
            if (requestedForm) throw FormRequirements.invalid("表单规则语法错误");
            ruleMap.put("spelExpression", defaultSpelForDomain(presetId, domain));
            payload.put("_ruleFallback",true);
        }
        payload.put("rule", ruleMap);

        // 4. actions (确保至少有 1 个完整的 Action 动态表单)
        List<Map<String, Object>> actions = new ArrayList<>();
        if (payload.get("actions") instanceof List<?> rawActions) {
            for (Object item : rawActions) {
                if (item instanceof Map<?, ?> m) {
                    Map<String, Object> act = new LinkedHashMap<>((Map<String, Object>) m);
                    String ac = strOr(act.get("actionCode"), "").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_\\-]", "_");
                    if (ac.isBlank()) continue;
                    act.put("actionCode", ac);
                    act.putIfAbsent("actionName", ac);
                    act.put("targetObjectType", strOr(act.get("targetObjectType"), primaryTypeCode));
                    act.put("adapterMode", strOr(act.get("adapterMode"), "HOSTED_LEDGER"));
                    act.putIfAbsent("sceneDescription", "面向「" + act.get("actionName") + "」的动态交互表单与合规落盘动作");
                    if (!(act.get("triggerIntents") instanceof List<?>)) {
                        act.put("triggerIntents", List.of(String.valueOf(act.get("actionName"))));
                    }
                    if (!(act.get("boundRuleCodes") instanceof List<?>)) {
                        act.put("boundRuleCodes", List.of(ruleCode));
                    }
                    if (!(act.get("sodForbiddenRoles") instanceof List<?>)) {
                        act.put("sodForbiddenRoles", List.of("GROUP_SUPERVISOR"));
                    }
                    if (!(act.get("processRuleConfig") instanceof Map<?, ?>)) {
                        act.put("processRuleConfig", Map.of("parallelSpareLock", true));
                    }
                    // 确保 formSchema.fields 存在
                    Map<String, Object> formSchema = act.get("formSchema") instanceof Map<?, ?> fm
                            ? new LinkedHashMap<>((Map<String, Object>) fm) : new LinkedHashMap<>();
                    if (!(formSchema.get("fields") instanceof List<?> fl) || fl.isEmpty()) {
                        formSchema.put("fields", deriveFieldsFromObjectType(objectTypes.get(0)));
                    }
                    act.put("formSchema", formSchema);
                    actions.add(act);
                }
            }
        }
        if (actions.isEmpty()) {
            String autoActionCode = "ACTION_" + domain + "_HANDLE";
            Map<String, Object> defaultAction = new LinkedHashMap<>();
            defaultAction.put("actionCode", autoActionCode);
            defaultAction.put("actionName", objectTypes.get(0).get("typeName") + "处置派单");
            defaultAction.put("targetObjectType", primaryTypeCode);
            defaultAction.put("adapterMode", "HOSTED_LEDGER");
            defaultAction.put("sceneDescription", "基于萃取结果自动生成的业务办理表单");
            defaultAction.put("triggerIntents", List.of("发起处置", "派单办理", String.valueOf(objectTypes.get(0).get("typeName"))));
            defaultAction.put("formSchema", Map.of("fields", deriveFieldsFromObjectType(objectTypes.get(0))));
            defaultAction.put("boundRuleCodes", List.of(ruleCode));
            defaultAction.put("processRuleConfig", Map.of("parallelSpareLock", true, "abRoleTransfer", true));
            defaultAction.put("sodForbiddenRoles", List.of("GROUP_SUPERVISOR"));
            actions.add(defaultAction);
        }
        payload.put("actions", actions);
        String primaryActionCode = strOr(actions.get(0).get("actionCode"), "ACTION_DISPATCH_WORKORDER");
        if (strOr(ruleMap.get("boundActionCode"), "").isBlank()) {
            ruleMap.put("boundActionCode", primaryActionCode);
        }

        // 5. simulation 校验与绑定修正（兼容 plans 直接放在 simulation 下或缺失时的自动补全）
        Map<String, Object> sim = payload.get("simulation") instanceof Map<?, ?> rawSim
                ? new LinkedHashMap<>((Map<String, Object>) rawSim) : new LinkedHashMap<>();
        String simCode = strOr(sim.get("simCode"), "SIM_" + domain + "_PLAN");
        sim.put("simCode", simCode);
        sim.putIfAbsent("simName", strOr(payload.get("draftTitle"), "双方案决策沙盘"));
        sim.put("industryDomain", strOr(sim.get("industryDomain"), domain));
        sim.putIfAbsent("triggerObjectType", primaryTypeCode);

        Map<String, Object> cfg = sim.get("strategyConfig") instanceof Map<?, ?> cm
                ? new LinkedHashMap<>((Map<String, Object>) cm) : new LinkedHashMap<>();
        cfg.putIfAbsent("simCode", simCode);
        cfg.putIfAbsent("triggerObject", primaryTypeCode);

        List<?> rawPlans = cfg.get("plans") instanceof List<?> lp && !lp.isEmpty()
                ? lp
                : (sim.get("plans") instanceof List<?> sp && !sp.isEmpty() ? sp : List.of());

        List<Map<String, Object>> normalizedPlans = new ArrayList<>();
        for (Object p : rawPlans) {
            if (p instanceof Map<?, ?> pm) {
                Map<String, Object> planCopy = new LinkedHashMap<>((Map<String, Object>) pm);
                if (strOr(planCopy.get("bindAction"), "").isBlank()) {
                    planCopy.put("bindAction", primaryActionCode);
                }
                normalizedPlans.add(planCopy);
            }
        }
        if (normalizedPlans.isEmpty()) {
            normalizedPlans.add(new LinkedHashMap<>(Map.of(
                    "planId", "PLAN_A",
                    "title", "方案 A：合规优先标准处置",
                    "metrics", List.of(
                            Map.of("label", "影响范围", "expr", "0", "unit", "项"),
                            Map.of("label", "预估成本", "expr", "300", "unit", "元"),
                            Map.of("label", "响应耗时", "expr", "15", "unit", "分钟")
                    ),
                    "checkRules", List.of(ruleCode),
                    "bindAction", primaryActionCode
            )));
            normalizedPlans.add(new LinkedHashMap<>(Map.of(
                    "planId", "PLAN_B",
                    "title", "方案 B：应急降级保底处置",
                    "metrics", List.of(
                            Map.of("label", "影响范围", "expr", "50", "unit", "项"),
                            Map.of("label", "预估成本", "expr", "0", "unit", "元"),
                            Map.of("label", "响应耗时", "expr", "45", "unit", "分钟")
                    ),
                    "checkRules", List.of(),
                    "bindAction", primaryActionCode
            )));
        }
        cfg.put("plans", normalizedPlans);
        sim.put("strategyConfig", cfg);
        payload.put("simulation", sim);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> deriveFieldsFromObjectType(Map<String, Object> ot) {
        List<Map<String, Object>> fields = new ArrayList<>();
        if (ot.get("fieldSchema") instanceof List<?> fs) {
            for (Object item : fs) {
                if (item instanceof Map<?, ?> fm) {
                    String k = strOr(fm.get("key"), strOr(fm.get("name"), ""));
                    if (k.isBlank()) continue;
                    Map<String, Object> f = new LinkedHashMap<>();
                    f.put("name", k);
                    f.put("label", strOr(fm.get("label"), k));
                    f.put("type", strOr(fm.get("type"), "string"));
                    f.put("required", Boolean.TRUE.equals(fm.get("required")));
                    fields.add(f);
                }
            }
        }
        if (fields.isEmpty()) {
            fields.add(Map.of("name", "targetCode", "label", "关联对象编号", "type", "string", "required", true));
            fields.add(Map.of("name", "selectedPlan", "label", "处置方案", "type", "string", "required", true));
            fields.add(Map.of("name", "assigneeCode", "label", "处置责任人", "type", "string", "required", true));
        }
        return fields;
    }

    private Map<String, Object> loadDraftOrThrow(String draftCode, UserContext ctx) {
        List<Map<String, Object>> rows = jdbcTemplate.query(
                """
                SELECT e.draft_code, e.draft_title, e.industry_domain,
                       COALESCE(d.domain_name, e.industry_domain) AS industry_domain_name,
                       e.source_materials::text AS source_materials,
                       e.draft_payload::text AS draft_payload,
                       e.impact_scan_result::text AS impact_scan_result,
                       e.status, e.created_by, e.created_at, e.published_by, e.published_at
                FROM extraction_draft e
                LEFT JOIN sys_industry_domain d ON d.domain_code = e.industry_domain
                WHERE e.draft_code = ? AND e.created_by = ? FOR UPDATE OF e
                """,
                (rs, rowNum) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("draftCode", rs.getString("draft_code"));
                    m.put("draftTitle", rs.getString("draft_title"));
                    m.put("industryDomain", rs.getString("industry_domain"));
                    m.put("industryDomainName", rs.getString("industry_domain_name"));
                    m.put("sourceMaterials", parseAny(rs.getString("source_materials"), List.of()));
                    m.put("draftPayload", parseAny(rs.getString("draft_payload"), Map.of()));
                    m.put("impactScanResult", parseAny(rs.getString("impact_scan_result"), Map.of()));
                    m.put("status", rs.getString("status"));
                    m.put("createdBy", rs.getString("created_by"));
                    m.put("createdAt", rs.getObject("created_at") != null ? rs.getObject("created_at").toString() : null);
                    m.put("publishedBy", rs.getString("published_by"));
                    m.put("publishedAt", rs.getObject("published_at") != null ? rs.getObject("published_at").toString() : null);
                    return m;
                },
                draftCode, ctx.getUserCode()
        );
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到萃取草稿: " + draftCode);
        }
        return rows.get(0);
    }

    /**
     * 从 sys_industry_domain 表动态读取行业域信息；若未指定，默认取首个启用中的行业域。
     */
    private DomainInfo resolveIndustryDomain(Object requested) {
        String code = strOr(requested, "").toUpperCase(Locale.ROOT);
        if (!code.isBlank()) {
            List<DomainInfo> matched = jdbcTemplate.query(
                    "SELECT domain_code, domain_name, description FROM sys_industry_domain WHERE domain_code = ?",
                    (rs, rowNum) -> new DomainInfo(
                            rs.getString("domain_code"),
                            rs.getString("domain_name"),
                            rs.getString("description") != null ? rs.getString("description") : ""
                    ),
                    code
            );
            if (!matched.isEmpty()) {
                return matched.get(0);
            }
            return new DomainInfo(code, code, "");
        }
        List<DomainInfo> activeList = jdbcTemplate.query(
                "SELECT domain_code, domain_name, description FROM sys_industry_domain WHERE status = 'ACTIVE' ORDER BY sort_order ASC, id ASC LIMIT 1",
                (rs, rowNum) -> new DomainInfo(
                        rs.getString("domain_code"),
                        rs.getString("domain_name"),
                        rs.getString("description") != null ? rs.getString("description") : ""
                )
        );
        if (!activeList.isEmpty()) {
            return activeList.get(0);
        }
        return new DomainInfo("GENERAL", "全集团通用", "");
    }

    private record DomainInfo(String domainCode, String domainName, String description) {}

    private Map<String, Object> buildDeterministicFallbackPayload(String presetId, String domain, String title, String docText) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("draftTitle", title);
        boolean isWater = "WATER".equalsIgnoreCase(domain) || "water".equals(presetId);

        String typeCode = isWater ? "WaterPump" : "HostedBusLedger";
        String ruleCode = isWater ? "RULE-WATER-07" : ("excel".equals(presetId) ? "RULE-EXCEL-01" : "RULE-SAFE-12");
        String actionCode = isWater ? "ACTION_WATER_PUMP_SWITCH" : "ACTION_BUS_STANDBY_DISPATCH";

        payload.put("summary", isWater
                ? "围绕加压泵站低压应急切泵与抢修派单，生成图元本体、切泵表单、0.28MPa 红线与双方案沙盘。"
                : "围绕新能源公交备车顶班与基层台账托管，生成图元本体、派工表单、SOC 60% 红线与双方案沙盘。");

        payload.put("objectTypes", List.of(new LinkedHashMap<>(Map.of(
                "typeCode", typeCode,
                "typeName", isWater ? "加压泵站机组" : "基层公交轻托管台账",
                "industryDomain", domain,
                "adapterMode", "HOSTED_LEDGER",
                "sceneDescription", isWater
                        ? "记录加压泵站运行水压、变频器温度、备用机组健康度与应急保压告警状态。"
                        : "记录公交运营车辆、纯电备车剩余电量 SOC、线路排班与报修工单状态。",
                "aliases", isWater ? List.of("水泵", "加压站", "备用泵", "掉压告警") : List.of("备车", "顶班车", "公交台账", "车牌报修"),
                "fieldSchema", isWater
                        ? List.of(
                                Map.of("key", "pumpId", "label", "机组编号", "type", "string", "required", true, "searchable", true),
                                Map.of("key", "pressureMpa", "label", "出口压力", "type", "number", "required", true, "searchable", false, "unit", "MPa"),
                                Map.of("key", "inverterTemp", "label", "变频器温度", "type", "number", "required", false, "searchable", false, "unit", "℃"),
                                Map.of("key", "runStatus", "label", "运行状态", "type", "enum", "required", true, "searchable", true)
                        )
                        : List.of(
                                Map.of("key", "plateNo", "label", "车牌号", "type", "string", "required", true, "searchable", true),
                                Map.of("key", "soc", "label", "剩余电量", "type", "number", "required", true, "searchable", true, "unit", "%"),
                                Map.of("key", "faultSummary", "label", "故障或状态描述", "type", "string", "required", true, "searchable", true),
                                Map.of("key", "depotName", "label", "所属场站", "type", "string", "required", true, "searchable", true)
                        )
        ))));

        payload.put("linkTypes", List.of(new LinkedHashMap<>(Map.of(
                "linkCode", isWater ? "LINK_PUMP_INCIDENT" : "LINK_LEDGER_INCIDENT",
                "linkName", isWater ? "泵站机组关联异常事件" : "托管台账关联故障工单",
                "sourceObjectType", typeCode,
                "targetObjectType", "Incident",
                "cardinality", "ONE_TO_MANY",
                "joinRule", Map.of("sourceField", isWater ? "pumpId" : "plateNo", "targetField", "assetCode", "scope", "SAME_DEPOT"),
                "semanticDesc", isWater ? "从加压泵站机组关联历史掉压告警与应急抢修单。" : "从基层台账车辆关联历史故障报修与顶班派单记录。"
        ))));

        payload.put("actions", List.of(new LinkedHashMap<>(Map.of(
                "actionCode", actionCode,
                "actionName", isWater ? "应急切泵与抢修派单" : "新能源备车顶班派单",
                "targetObjectType", typeCode,
                "adapterMode", "HOSTED_LEDGER",
                "sceneDescription", isWater
                        ? "出口压力跌破红线时快速启用达标备用机组并同步派发变频器检修单。"
                        : "早高峰车辆停运时校验备用车 SOC≥60% 并派发顶班与维修工单。",
                "triggerIntents", isWater ? List.of("切备用泵", "泵站保压", "派抢修班") : List.of("调备用车", "顶班派单", "故障报修"),
                "formSchema", Map.of("fields", isWater
                        ? List.of(
                                Map.of("name", "pumpId", "label", "故障主泵编号", "type", "string", "required", true, "defaultValue", "PUMP-N1-02"),
                                Map.of("name", "pressureMpa", "label", "当前出口水压(MPa)", "type", "number", "required", true, "defaultValue", "0.24"),
                                Map.of("name", "backupPumpId", "label", "启用备用机组", "type", "string", "required", true, "defaultValue", "PUMP-N1-03"),
                                Map.of("name", "assigneeCode", "label", "抢修班组负责人", "type", "string", "required", true, "defaultValue", "李师傅")
                        )
                        : List.of(
                                Map.of("name", "plateNo", "label", "故障车牌号", "type", "string", "required", true, "defaultValue", "粤A·88210"),
                                Map.of("name", "backupVehicleSoc", "label", "顶班车电量 SOC(%)", "type", "number", "required", true, "defaultValue", "86"),
                                Map.of("name", "backupAssetCode", "label", "顶班备用车", "type", "string", "required", true, "defaultValue", "粤A·88295"),
                                Map.of("name", "assigneeCode", "label", "机务维修责任人", "type", "string", "required", true, "defaultValue", "李师傅")
                        )),
                "boundRuleCodes", List.of(ruleCode),
                "processRuleConfig", Map.of("greenChannelEnabled", false, "parallelSpareLock", true, "abRoleTransfer", true),
                "sodForbiddenRoles", List.of("GROUP_SUPERVISOR")
        ))));

        payload.put("rule", new LinkedHashMap<>(Map.of(
                "ruleCode", ruleCode,
                "ruleName", isWater ? "泵站出口低压保压切换红线" : "新能源公交安全运营与台账红线",
                "kbId", isWater ? "KB_WATER_OPS" : "KB_BUS_SAFE",
                "docRefNo", isWater ? "水务运字〔2026〕07号" : "交集安字〔2026〕12号",
                "originalText", docText.isBlank() ? "出口压力骤降或电量不达标时触发合规拦截并优先切换达标备用资源。" : trimToMax(docText, 400),
                "spelExpression", defaultSpelForDomain(presetId, domain),
                "enforcementLevel", "HARD_BLOCK",
                "boundActionCode", actionCode,
                "violationMessage", "触发规章 [" + ruleCode + "] 合规红线，请优先选用达标备用资源！"
        )));

        String simCode = isWater ? "SIM_WATER_PUMP" : "SIM_BUS_BREAKDOWN_V2";
        payload.put("simulation", new LinkedHashMap<>(Map.of(
                "simCode", simCode,
                "simName", isWater ? "加压泵站切备泵 vs 降压保供双方案沙盘" : "公交备车顶班 vs 拉大间隔双方案沙盘",
                "industryDomain", domain,
                "triggerObjectType", typeCode,
                "summary", isWater
                        ? "方案 A：切换 3# 达标备用泵（停水 0 户，成本 340 元） vs 方案 B：降压保供等待维修（影响高区 1200 户）"
                        : "方案 A：调配同场站 SOC≥60% 备用车顶班 vs 方案 B：拉大后续两班发车间隔",
                "strategyConfig", Map.of(
                        "simCode", simCode,
                        "triggerObject", typeCode,
                        "plans", List.of(
                                Map.of("planId", "PLAN_A", "title", isWater ? "方案 A：切换 3# 达标备用泵保压" : "方案 A：同场站达标备用车顶班",
                                        "metrics", List.of(
                                                Map.of("label", "影响户/人数", "expr", "0", "unit", isWater ? "户" : "人"),
                                                Map.of("label", "额外成本", "expr", isWater ? "340" : "120", "unit", "元"),
                                                Map.of("label", "响应耗时", "expr", "15", "unit", "分钟")
                                        ),
                                        "checkRules", List.of(ruleCode), "bindAction", actionCode),
                                Map.of("planId", "PLAN_B", "title", isWater ? "方案 B：降压保供等待维修" : "方案 B：拉大发车间隔消化客流",
                                        "metrics", List.of(
                                                Map.of("label", "影响户/人数", "expr", isWater ? "1200" : "42", "unit", isWater ? "户" : "人"),
                                                Map.of("label", "额外成本", "expr", "0", "unit", "元"),
                                                Map.of("label", "响应耗时", "expr", "45", "unit", "分钟")
                                        ),
                                        "checkRules", List.of(), "bindAction", actionCode)
                        )
                )
        )));

        payload.put("experience", Map.of(
                "experienceTitle", isWater ? "变频器过温低压应急切泵要点" : "纯电备车顶班电量核验要点",
                "experienceContent", isWater
                        ? "出口压力持续低于 0.28MPa 满 3 分钟时先切 3# 备泵稳压，再断电排查主泵变频器风道与散热模块。"
                        : "早高峰顶班前优先筛选同场站 SOC≥60% 待命车辆，并同步通知机务预锁高压插接件备件。",
                "savedMinutes", 75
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

    private String trimToMax(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private Set<String> toUpperOrRawSet(Object val, boolean upper) {
        Set<String> set = new LinkedHashSet<>();
        if (val instanceof Collection<?> col) {
            for (Object item : col) {
                if (item == null) continue;
                String s = String.valueOf(item).trim();
                if (!s.isEmpty()) {
                    set.add(upper ? s.toUpperCase(Locale.ROOT) : s);
                }
            }
        }
        return set;
    }
}
