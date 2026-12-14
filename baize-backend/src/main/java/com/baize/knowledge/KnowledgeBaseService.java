package com.baize.knowledge;

import com.baize.agent.OpenAiCompatibleLlmClient;
import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.extraction.MaterialParserService;
import com.baize.security.FourDimPermissionGuard;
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

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 业务分类知识库与文档切片治理服务：
 * - 知识库目录（kb_space）全生命周期 CRUD、行业域分类、安全密级与适用场景路由配置；
 * - 角色 KB-ACL 双向联动授权（直接同步 sys_role.default_kb_ids，实时驱动四维权限网关）；
 * - 文档切片（kb_document_chunk）增删改查、关键词检索与多格式文件（PDF/DOCX/TXT/MD/表格）解析切分入库；
 * - 智能体自主路由试算（实时区分已授权命中库与 KB-ACL 拦截库）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    private static final Set<String> VALID_DOC_TYPES = Set.of("SOP", "RULES");
    private static final Set<String> VALID_SECURITY_LEVELS = Set.of("PUBLIC", "INTERNAL", "CONFIDENTIAL");
    private static final Set<String> VALID_STATUSES = Set.of("ACTIVE", "ARCHIVED", "DRAFT");
    private static final Pattern ARTICLE_HEADING = Pattern.compile("(?m)^(?:第[一二三四五六七八九十百0-9]+条|#{1,3}\\s+|[0-9]+[.、]\\s+)");
    private static final Pattern TOKEN_SPLIT = Pattern.compile("[\\s,，。；;：:！？!?()（）【】\\[\\]、“”\"'‘’/\\\\|]+");

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final FourDimPermissionGuard permissionGuard;
    private final AuditLogService auditLogService;
    private final MaterialParserService materialParserService;
    private final OpenAiCompatibleLlmClient llmClient;

    private final ConcurrentHashMap<String, ParsedUploadSession> uploadSessionCache = new ConcurrentHashMap<>();

    @FunctionalInterface
    public interface StreamEventEmitter {
        void emit(String eventType, Object data);
    }

    private record ParsedUploadSession(
            String sessionId,
            String fileName,
            String extension,
            String extractedText,
            int charCount,
            int pageCount,
            String createdBy,
            long createdAtMs
    ) {}

    /**
     * 查询业务分类知识库目录，自动计算当前用户 KB-ACL 授权状态、文档数、规章数与已授权角色列表。
     */
    public List<Map<String, Object>> listCatalog(
            UserContext ctx,
            String industryDomain,
            String docType,
            String keyword,
            boolean onlyAuthorized,
            boolean includeArchived
    ) {
        Map<String, List<String>> kbRolesMap = loadAuthorizedRolesByKb();
        Map<String, Long> chunkCounts = loadCounts(
                "SELECT kb_id, COUNT(*) AS cnt FROM kb_document_chunk WHERE status <> 'ARCHIVED' GROUP BY kb_id"
        );
        Map<String, Long> ruleCounts = loadCounts(
                "SELECT kb_id, COUNT(*) AS cnt FROM rule_definition WHERE status = 'ACTIVE' GROUP BY kb_id"
        );

        StringBuilder sql = new StringBuilder("""
                SELECT id, kb_id, kb_name, industry_domain, doc_type, scene_description,
                       security_level, owner_dept_code, tags::text AS tags, status,
                       created_by, created_at, updated_at
                FROM kb_space
                WHERE 1 = 1
                """);
        List<Object> params = new ArrayList<>();
        if (!includeArchived) {
            sql.append(" AND status = 'ACTIVE'");
        }
        if (industryDomain != null && !industryDomain.isBlank() && !"ALL".equalsIgnoreCase(industryDomain)) {
            sql.append(" AND industry_domain = ?");
            params.add(industryDomain.trim().toUpperCase(Locale.ROOT));
        }
        if (docType != null && !docType.isBlank() && !"ALL".equalsIgnoreCase(docType)) {
            sql.append(" AND doc_type = ?");
            params.add(docType.trim().toUpperCase(Locale.ROOT));
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim() + "%";
            sql.append(" AND (kb_id ILIKE ? OR kb_name ILIKE ? OR scene_description ILIKE ? OR tags::text ILIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY CASE WHEN doc_type = 'RULES' THEN 0 ELSE 1 END, id ASC");

        List<Map<String, Object>> rows = jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> {
                    String kbId = rs.getString("kb_id");
                    boolean authorized = isAuthorized(ctx, kbId);
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("kbId", kbId);
                    row.put("kbName", rs.getString("kb_name"));
                    row.put("industryDomain", rs.getString("industry_domain"));
                    row.put("docType", rs.getString("doc_type"));
                    row.put("sceneDescription", rs.getString("scene_description") != null ? rs.getString("scene_description") : "");
                    row.put("securityLevel", rs.getString("security_level"));
                    row.put("ownerDeptCode", rs.getString("owner_dept_code"));
                    row.put("tags", parseStringList(rs.getString("tags")));
                    row.put("status", rs.getString("status"));
                    row.put("authorized", authorized);
                    row.put("chunkCount", chunkCounts.getOrDefault(kbId, 0L));
                    row.put("ruleCount", ruleCounts.getOrDefault(kbId, 0L));
                    row.put("authorizedRoleCodes", kbRolesMap.getOrDefault(kbId, List.of()));
                    row.put("createdBy", rs.getString("created_by"));
                    Timestamp updatedAt = rs.getTimestamp("updated_at");
                    row.put("updatedAt", updatedAt != null ? updatedAt.toInstant().toString() : null);
                    return row;
                },
                params.toArray()
        );

        if (onlyAuthorized) {
            return rows.stream().filter(r -> Boolean.TRUE.equals(r.get("authorized"))).toList();
        }
        return rows;
    }

    public Map<String, Object> getSpace(String kbId, UserContext ctx) {
        String code = normalizeCode(kbId);
        List<Map<String, Object>> all = listCatalog(ctx, null, null, null, false, true);
        return all.stream()
                .filter(m -> code.equals(m.get("kbId")))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "未找到知识库: " + kbId));
    }

    @Transactional
    public Map<String, Object> createSpace(Map<String, Object> payload, UserContext ctx) {
        assertManagePermission(ctx);
        String kbId = requireKbCode(payload.get("kbId"));
        String kbName = requireStr(payload.get("kbName"), "知识库名称不能为空");
        String industryDomain = strOr(payload.get("industryDomain"), "GENERAL").toUpperCase(Locale.ROOT);
        String docType = normalizeDocType(payload.get("docType"));
        String sceneDescription = strOr(payload.get("sceneDescription"), "适用场景：" + kbName);
        String securityLevel = normalizeSecurityLevel(payload.get("securityLevel"));
        String ownerDeptCode = strOr(payload.get("ownerDeptCode"), ctx.getDeptCode() != null ? ctx.getDeptCode() : "GROUP_HQ");
        List<String> tags = toStringList(payload.get("tags"));

        Long exists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM kb_space WHERE kb_id = ?", Long.class, kbId);
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "知识库编码 [" + kbId + "] 已存在");
        }

        jdbcTemplate.update(
                """
                INSERT INTO kb_space (
                    kb_id, kb_name, industry_domain, doc_type, scene_description,
                    security_level, owner_dept_code, tags, status, created_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, 'ACTIVE', ?)
                """,
                kbId, kbName, industryDomain, docType, sceneDescription,
                securityLevel, ownerDeptCode, toJson(tags), ctx.getUserCode()
        );

        if (payload.containsKey("authorizedRoleCodes")) {
            syncSpaceRolesInternal(kbId, toStringList(payload.get("authorizedRoleCodes")));
        }

        auditLogService.recordAllowed(
                ctx, "KB_MANAGE", "KB:" + kbId,
                String.format("%s 新建知识库 [%s - %s]（类型=%s，密级=%s）", ctx.getDisplayName(), kbId, kbName, docType, securityLevel),
                List.of(),
                Map.of("action", "CREATE_SPACE", "kbId", kbId, "docType", docType, "securityLevel", securityLevel)
        );
        return getSpace(kbId, ctx);
    }

    @Transactional
    public Map<String, Object> updateSpace(String kbId, Map<String, Object> payload, UserContext ctx) {
        assertManagePermission(ctx);
        Map<String, Object> existing = getSpace(kbId, ctx);
        String code = String.valueOf(existing.get("kbId"));
        String kbName = requireStr(payload.getOrDefault("kbName", existing.get("kbName")), "知识库名称不能为空");
        String industryDomain = strOr(payload.getOrDefault("industryDomain", existing.get("industryDomain")), "GENERAL")
                .toUpperCase(Locale.ROOT);
        String docType = normalizeDocType(payload.getOrDefault("docType", existing.get("docType")));
        String sceneDescription = strOr(payload.getOrDefault("sceneDescription", existing.get("sceneDescription")), "");
        String securityLevel = normalizeSecurityLevel(payload.getOrDefault("securityLevel", existing.get("securityLevel")));
        String ownerDeptCode = strOr(payload.getOrDefault("ownerDeptCode", existing.get("ownerDeptCode")), "GROUP_HQ");
        String status = normalizeStatus(payload.getOrDefault("status", existing.get("status")));
        List<String> tags = payload.containsKey("tags")
                ? toStringList(payload.get("tags"))
                : toStringList(existing.get("tags"));

        jdbcTemplate.update(
                """
                UPDATE kb_space
                SET kb_name = ?, industry_domain = ?, doc_type = ?, scene_description = ?,
                    security_level = ?, owner_dept_code = ?, tags = ?::jsonb, status = ?, updated_at = NOW()
                WHERE kb_id = ?
                """,
                kbName, industryDomain, docType, sceneDescription,
                securityLevel, ownerDeptCode, toJson(tags), status, code
        );

        // 同步刷新切片表冗余展示字段，保持全平台查询一致
        jdbcTemplate.update(
                """
                UPDATE kb_document_chunk
                SET kb_name = ?, doc_type = ?, scene_description = ?, security_level = ?, updated_at = NOW()
                WHERE kb_id = ?
                """,
                kbName, docType, sceneDescription, securityLevel, code
        );

        if (payload.containsKey("authorizedRoleCodes")) {
            syncSpaceRolesInternal(code, toStringList(payload.get("authorizedRoleCodes")));
        }

        auditLogService.recordAllowed(
                ctx, "KB_MANAGE", "KB:" + code,
                String.format("%s 更新知识库 [%s - %s]", ctx.getDisplayName(), code, kbName),
                List.of(),
                Map.of("action", "UPDATE_SPACE", "kbId", code, "docType", docType, "securityLevel", securityLevel, "status", status)
        );
        return getSpace(code, ctx);
    }

    @Transactional
    public Map<String, Object> syncSpaceRoles(String kbId, List<String> roleCodes, UserContext ctx) {
        assertManagePermission(ctx);
        Map<String, Object> existing = getSpace(kbId, ctx);
        String code = String.valueOf(existing.get("kbId"));
        List<String> cleanRoles = roleCodes != null ? new ArrayList<>(new LinkedHashSet<>(roleCodes)) : List.of();
        syncSpaceRolesInternal(code, cleanRoles);

        auditLogService.recordAllowed(
                ctx, "KB_ACL_SYNC", "KB:" + code,
                String.format("%s 调整知识库 [%s] 角色授权（KB-ACL）：%s", ctx.getDisplayName(), code, cleanRoles),
                List.of(),
                Map.of("kbId", code, "authorizedRoleCodes", cleanRoles)
        );
        return getSpace(code, ctx);
    }

    @Transactional
    public void deleteSpace(String kbId, UserContext ctx) {
        assertManagePermission(ctx);
        Map<String, Object> existing = getSpace(kbId, ctx);
        String code = String.valueOf(existing.get("kbId"));

        Long activeRules = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rule_definition WHERE kb_id = ? AND status = 'ACTIVE'",
                Long.class,
                code
        );
        if (activeRules != null && activeRules > 0) {
            throw new BizException(
                    ErrorCode.CONFLICT,
                    "知识库 [" + code + "] 下仍有 " + activeRules + " 条生效中的强制规章 Rules，请先停用或删除关联规章后再删除知识库"
            );
        }

        jdbcTemplate.update("DELETE FROM kb_document_chunk WHERE kb_id = ?", code);
        jdbcTemplate.update("DELETE FROM kb_space WHERE kb_id = ?", code);
        syncSpaceRolesInternal(code, List.of());

        auditLogService.recordAllowed(
                ctx, "KB_MANAGE", "KB:" + code,
                String.format("%s 删除知识库 [%s - %s]", ctx.getDisplayName(), code, existing.get("kbName")),
                List.of(),
                Map.of("action", "DELETE_SPACE", "kbId", code)
        );
    }

    /**
     * 按知识库编码检索文档切片（强制执行维度 ③ KB-ACL 硬隔离，未授权直接 403 红牌拦回并入审计账本）。
     */
    public List<Map<String, Object>> searchChunks(String kbId, String keyword, UserContext ctx) {
        String code = normalizeCode(kbId);
        permissionGuard.assertKbAccess(ctx, code);

        StringBuilder sql = new StringBuilder("""
                SELECT id, chunk_code, kb_id, kb_name, doc_type, scene_description,
                       doc_title, doc_ref_no, content, security_level,
                       tags::text AS tags, source_file_name, effective_date, status,
                       updated_by, created_at, updated_at
                FROM kb_document_chunk
                WHERE kb_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(code);
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim() + "%";
            sql.append(" AND (doc_title ILIKE ? OR doc_ref_no ILIKE ? OR content ILIKE ? OR tags::text ILIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append(" ORDER BY id DESC");

        return jdbcTemplate.query(sql.toString(), this::mapChunkRow, params.toArray());
    }

    @Transactional
    public Map<String, Object> createChunk(String kbId, Map<String, Object> payload, UserContext ctx) {
        assertManagePermission(ctx);
        Map<String, Object> space = getSpace(kbId, ctx);
        String code = String.valueOf(space.get("kbId"));

        String chunkCode = strOr(payload.get("chunkCode"), "");
        if (chunkCode.isBlank()) {
            chunkCode = "KB-DOC-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        } else {
            chunkCode = chunkCode.toUpperCase(Locale.ROOT);
        }
        String docTitle = requireStr(payload.get("docTitle"), "文档/条款标题不能为空");
        String content = requireStr(payload.get("content"), "文档正文内容不能为空");
        String docRefNo = strOr(payload.get("docRefNo"), "");
        String docType = payload.containsKey("docType")
                ? normalizeDocType(payload.get("docType"))
                : String.valueOf(space.get("docType"));
        String effectiveDate = strOr(payload.get("effectiveDate"), LocalDate.now().toString());
        String sourceFileName = strOr(payload.get("sourceFileName"), "");
        List<String> tags = toStringList(payload.get("tags"));

        Long exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM kb_document_chunk WHERE chunk_code = ?", Long.class, chunkCode
        );
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.CONFLICT, "文档切片编码 [" + chunkCode + "] 已存在");
        }

        jdbcTemplate.update(
                """
                INSERT INTO kb_document_chunk (
                    chunk_code, kb_id, kb_name, doc_type, scene_description,
                    doc_title, doc_ref_no, content, security_level,
                    tags, source_file_name, effective_date, status, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, 'ACTIVE', ?)
                """,
                chunkCode, code, space.get("kbName"), docType, space.get("sceneDescription"),
                docTitle, docRefNo, content, space.get("securityLevel"),
                toJson(tags), sourceFileName.isBlank() ? null : sourceFileName, effectiveDate, ctx.getUserCode()
        );

        auditLogService.recordAllowed(
                ctx, "KB_MANAGE", "KB_CHUNK:" + chunkCode,
                String.format("%s 向知识库 [%s] 新增文档切片 [%s]", ctx.getDisplayName(), code, docTitle),
                List.of(),
                Map.of("action", "CREATE_CHUNK", "kbId", code, "chunkCode", chunkCode, "docRefNo", docRefNo)
        );
        return findChunkByCode(chunkCode);
    }

    @Transactional
    public Map<String, Object> updateChunk(String chunkCode, Map<String, Object> payload, UserContext ctx) {
        assertManagePermission(ctx);
        Map<String, Object> existing = findChunkByCode(chunkCode);
        String code = String.valueOf(existing.get("chunkCode"));

        String docTitle = requireStr(payload.getOrDefault("docTitle", existing.get("docTitle")), "文档标题不能为空");
        String content = requireStr(payload.getOrDefault("content", existing.get("content")), "正文内容不能为空");
        String docRefNo = strOr(payload.getOrDefault("docRefNo", existing.get("docRefNo")), "");
        String docType = normalizeDocType(payload.getOrDefault("docType", existing.get("docType")));
        String effectiveDate = strOr(payload.getOrDefault("effectiveDate", existing.get("effectiveDate")), "");
        String status = normalizeStatus(payload.getOrDefault("status", existing.get("status")));
        List<String> tags = payload.containsKey("tags")
                ? toStringList(payload.get("tags"))
                : toStringList(existing.get("tags"));

        jdbcTemplate.update(
                """
                UPDATE kb_document_chunk
                SET doc_title = ?, doc_ref_no = ?, doc_type = ?, content = ?,
                    tags = ?::jsonb, effective_date = ?, status = ?, updated_by = ?, updated_at = NOW()
                WHERE chunk_code = ?
                """,
                docTitle, docRefNo, docType, content,
                toJson(tags), effectiveDate, status, ctx.getUserCode(), code
        );

        auditLogService.recordAllowed(
                ctx, "KB_MANAGE", "KB_CHUNK:" + code,
                String.format("%s 更新文档切片 [%s - %s]", ctx.getDisplayName(), code, docTitle),
                List.of(),
                Map.of("action", "UPDATE_CHUNK", "chunkCode", code, "kbId", existing.get("kbId"))
        );
        return findChunkByCode(code);
    }

    @Transactional
    public void deleteChunk(String chunkCode, UserContext ctx) {
        assertManagePermission(ctx);
        Map<String, Object> existing = findChunkByCode(chunkCode);
        String code = String.valueOf(existing.get("chunkCode"));
        jdbcTemplate.update("DELETE FROM kb_document_chunk WHERE chunk_code = ?", code);

        auditLogService.recordAllowed(
                ctx, "KB_MANAGE", "KB_CHUNK:" + code,
                String.format("%s 删除文档切片 [%s - %s]", ctx.getDisplayName(), code, existing.get("docTitle")),
                List.of(),
                Map.of("action", "DELETE_CHUNK", "chunkCode", code, "kbId", existing.get("kbId"))
        );
    }

    /**
     * 多格式制度文件上传解析并切分入库（支持 PDF / DOCX / TXT / MD / 表格）。
     */
    @Transactional
    public Map<String, Object> uploadDocumentToKb(
            String kbId,
            MultipartFile file,
            String docRefNo,
            String effectiveDate,
            boolean autoSplit,
            UserContext ctx
    ) {
        assertManagePermission(ctx);
        Map<String, Object> space = getSpace(kbId, ctx);
        String code = String.valueOf(space.get("kbId"));

        Map<String, Object> parsed = materialParserService.parseUploadedMaterial(file, ctx);
        String extractedText = String.valueOf(parsed.getOrDefault("extractedText", "")).trim();
        String fileName = String.valueOf(parsed.getOrDefault("fileName", "document.txt"));
        if (extractedText.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "未能从文件 [" + fileName + "] 中提取到有效正文内容");
        }

        String baseTitle = fileName.replaceFirst("\\.[^.]+$", "");
        List<String> segments = autoSplit ? splitIntoChunks(extractedText) : List.of(extractedText);
        List<Map<String, Object>> created = new ArrayList<>();
        String effDate = (effectiveDate != null && !effectiveDate.isBlank()) ? effectiveDate.trim() : LocalDate.now().toString();
        String refNo = docRefNo != null ? docRefNo.trim() : "";

        for (int i = 0; i < segments.size(); i++) {
            String seg = segments.get(i).trim();
            if (seg.isBlank()) continue;
            String title = segments.size() == 1
                    ? baseTitle
                    : extractSegmentTitle(seg, baseTitle + "（第 " + (i + 1) + " 节）");
            Map<String, Object> chunkPayload = new LinkedHashMap<>();
            chunkPayload.put("docTitle", title);
            chunkPayload.put("docRefNo", refNo);
            chunkPayload.put("content", seg);
            chunkPayload.put("sourceFileName", fileName);
            chunkPayload.put("effectiveDate", effDate);
            chunkPayload.put("tags", List.of("文件导入", String.valueOf(parsed.getOrDefault("extension", "doc")).toUpperCase(Locale.ROOT)));
            created.add(createChunk(code, chunkPayload, ctx));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("kbId", code);
        result.put("fileName", fileName);
        result.put("charCount", parsed.get("charCount"));
        result.put("pageCount", parsed.get("pageCount"));
        result.put("importedCount", created.size());
        result.put("chunks", created);
        return result;
    }

    /**
     * AI 智能上传分类（流式 SSE）：解析文件正文并调用大模型自动归类至最匹配的知识库（或建议新建知识库），
     * 全程推送思考过程，仅返回分类建议，不直接落库，等待用户人工核对确认后再调用 confirmClassifiedUpload 保存。
     */
    public Map<String, Object> classifyUploadedDocumentStream(
            MultipartFile file,
            String preferredModel,
            String hintKbId,
            UserContext ctx,
            StreamEventEmitter emitter
    ) {
        assertManagePermission(ctx);
        cleanupExpiredUploadSessions();
        long startMs = System.currentTimeMillis();
        String modelChoice = preferredModel;

        emitStage(emitter, "PARSING", "正在解析上传文件正文与结构");
        Map<String, Object> parsed = materialParserService.parseUploadedMaterial(file, ctx);
        String extractedText = String.valueOf(parsed.getOrDefault("extractedText", "")).trim();
        String fileName = String.valueOf(parsed.getOrDefault("fileName", "document.txt"));
        String extension = String.valueOf(parsed.getOrDefault("extension", "doc")).toUpperCase(Locale.ROOT);
        int charCount = parsed.get("charCount") instanceof Number n ? n.intValue() : extractedText.length();
        int pageCount = parsed.get("pageCount") instanceof Number n ? n.intValue() : 1;
        if (extractedText.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "未能从文件 [" + fileName + "] 中提取到有效正文内容");
        }

        String sessionId = "UPL-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        uploadSessionCache.put(sessionId, new ParsedUploadSession(
                sessionId, fileName, extension, extractedText, charCount, pageCount, ctx.getUserCode(), System.currentTimeMillis()
        ));

        List<Map<String, Object>> allSpaces = listCatalog(ctx, null, null, null, false, false);
        List<Map<String, Object>> domains = loadIndustryDomains();
        List<String> estimatedSegments = splitIntoChunks(extractedText);

        String systemPrompt = buildUploadClassifySystemPrompt();
        String userPrompt = buildUploadClassifyUserPrompt(fileName, extension, extractedText, hintKbId, allSpaces, domains);

        emitStage(emitter, "THINKING", llmClient.resolve(modelChoice).name() + " 正在分析文档主题并匹配知识库");

        OpenAiCompatibleLlmClient.LlmResponse llmResp = invokeLlmStream(
                modelChoice, systemPrompt, userPrompt, "正在生成智能分类建议 JSON", emitter
        );
        Optional<JsonNode> jsonOpt = llmResp.success() ? llmClient.parseJsonContent(llmResp.content()) : Optional.empty();
        String capturedReasoning = llmResp.reasoningContent() != null ? llmResp.reasoningContent().trim() : "";
        int totalTokens = llmResp.totalTokens();

        emitStage(emitter, "DONE", "AI 分类建议已生成，等待用户核对保存");

        Map<String, Object> recommendation = buildClassificationResult(
                jsonOpt.orElse(null),
                fileName,
                extractedText,
                hintKbId,
                allSpaces,
                domains,
                llmResp,
                capturedReasoning,
                totalTokens,
                System.currentTimeMillis() - startMs
        );
        recommendation.put("uploadSessionId", sessionId);
        recommendation.put("fileName", fileName);
        recommendation.put("extension", extension);
        recommendation.put("charCount", charCount);
        recommendation.put("pageCount", pageCount);
        recommendation.put("estimatedChunkCount", estimatedSegments.size());
        recommendation.put("textPreview", trimToMax(extractedText, 420));

        if (emitter != null) {
            emitter.emit("done", recommendation);
        }
        return recommendation;
    }

    /**
     * 用户确认 AI 分类结果后正式落库（支持导入已有知识库，或按推荐一键新建知识库并导入切片）。
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> confirmClassifiedUpload(Map<String, Object> payload, UserContext ctx) {
        assertManagePermission(ctx);
        String sessionId = requireStr(payload.get("uploadSessionId"), "上传会话已失效，请重新上传文件");
        ParsedUploadSession session = uploadSessionCache.get(sessionId);
        if (session == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传解析缓存已过期，请重新上传文件后再试");
        }

        boolean createNewKb = Boolean.TRUE.equals(payload.get("createNewKb"));
        String targetKbId;
        Map<String, Object> targetSpace;
        boolean createdNewSpace = false;

        if (createNewKb) {
            Map<String, Object> newKbPayload = payload.get("newKb") instanceof Map<?, ?> m
                    ? new LinkedHashMap<>((Map<String, Object>) m)
                    : new LinkedHashMap<>();
            if (!newKbPayload.containsKey("authorizedRoleCodes")) {
                newKbPayload.put("authorizedRoleCodes", List.of("CONFIG_ADMIN", "GROUP_SUPERVISOR"));
            }
            targetSpace = createSpace(newKbPayload, ctx);
            targetKbId = String.valueOf(targetSpace.get("kbId"));
            createdNewSpace = true;
        } else {
            targetKbId = normalizeCode(requireStr(payload.get("kbId"), "请选择目标知识库"));
            targetSpace = getSpace(targetKbId, ctx);
        }

        String docRefNo = strOr(payload.get("docRefNo"), "");
        String effectiveDate = strOr(payload.get("effectiveDate"), LocalDate.now().toString());
        boolean autoSplit = !payload.containsKey("autoSplit") || Boolean.TRUE.equals(payload.get("autoSplit"));
        List<String> customTags = toStringList(payload.get("tags"));

        String baseTitle = session.fileName().replaceFirst("\\.[^.]+$", "");
        List<String> segments = autoSplit ? splitIntoChunks(session.extractedText()) : List.of(session.extractedText());
        List<Map<String, Object>> created = new ArrayList<>();

        LinkedHashSet<String> mergedTags = new LinkedHashSet<>(customTags);
        mergedTags.add("AI分类导入");
        mergedTags.add(session.extension());

        for (int i = 0; i < segments.size(); i++) {
            String seg = segments.get(i).trim();
            if (seg.isBlank()) continue;
            String title = segments.size() == 1
                    ? baseTitle
                    : extractSegmentTitle(seg, baseTitle + "（第 " + (i + 1) + " 节）");
            Map<String, Object> chunkPayload = new LinkedHashMap<>();
            chunkPayload.put("docTitle", title);
            chunkPayload.put("docRefNo", docRefNo);
            chunkPayload.put("content", seg);
            chunkPayload.put("sourceFileName", session.fileName());
            chunkPayload.put("effectiveDate", effectiveDate);
            chunkPayload.put("tags", new ArrayList<>(mergedTags));
            created.add(createChunk(targetKbId, chunkPayload, ctx));
        }

        uploadSessionCache.remove(sessionId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("kbId", targetKbId);
        result.put("kbName", targetSpace.get("kbName"));
        result.put("createdNewSpace", createdNewSpace);
        result.put("fileName", session.fileName());
        result.put("charCount", session.charCount());
        result.put("pageCount", session.pageCount());
        result.put("importedCount", created.size());
        result.put("chunks", created);
        return result;
    }

    /**
     * 跨知识库授权检索（仅在当前用户已授权的知识库范围内检索）。
     */
    public List<Map<String, Object>> queryAuthorizedChunks(String keyword, String industryDomain, UserContext ctx) {
        List<Map<String, Object>> authSpaces = listCatalog(ctx, industryDomain, null, null, true, false);
        if (authSpaces.isEmpty()) {
            return List.of();
        }
        Set<String> allowedKbIds = new LinkedHashSet<>();
        for (Map<String, Object> s : authSpaces) {
            allowedKbIds.add(String.valueOf(s.get("kbId")));
        }

        String kw = keyword != null ? keyword.trim() : "";
        List<Map<String, Object>> results = new ArrayList<>();
        for (String kbId : allowedKbIds) {
            List<Map<String, Object>> chunks = jdbcTemplate.query(
                    """
                    SELECT id, chunk_code, kb_id, kb_name, doc_type, scene_description,
                           doc_title, doc_ref_no, content, security_level,
                           tags::text AS tags, source_file_name, effective_date, status,
                           updated_by, created_at, updated_at
                    FROM kb_document_chunk
                    WHERE kb_id = ? AND status = 'ACTIVE'
                    ORDER BY id ASC
                    """,
                    this::mapChunkRow,
                    kbId
            );
            for (Map<String, Object> c : chunks) {
                if (kw.isEmpty()) {
                    results.add(c);
                } else {
                    int score = scoreTextMatch(kw, extractQueryTerms(kw),
                            String.valueOf(c.get("docTitle")),
                            String.valueOf(c.get("docRefNo")),
                            String.valueOf(c.get("content")),
                            String.valueOf(c.get("tags")));
                    if (score > 0) {
                        c.put("matchScore", score);
                        results.add(c);
                    }
                }
            }
        }
        results.sort((a, b) -> Integer.compare(
                ((Number) b.getOrDefault("matchScore", 0)).intValue(),
                ((Number) a.getOrDefault("matchScore", 0)).intValue()
        ));
        return results;
    }

    /**
     * 智能体自主路由试算：
     * 根据自然语言提问，结合知识库适用场景、标签与切片内容评分，输出「已授权命中库」「KB-ACL 拦截库」「匹配强制规章」。
     * 未授权机密知识库绝不泄漏正文内容，仅提示已被 KB-ACL 拦截隔离。
     */
    public Map<String, Object> simulateRoute(String query, UserContext ctx) {
        String q = requireStr(query, "请输入自然语言测试问句");
        long startNano = System.nanoTime();
        List<String> terms = extractQueryTerms(q);
        List<Map<String, Object>> allSpaces = listCatalog(ctx, null, null, null, false, false);

        List<Map<String, Object>> allChunks = jdbcTemplate.query(
                """
                SELECT id, chunk_code, kb_id, kb_name, doc_type, scene_description,
                       doc_title, doc_ref_no, content, security_level,
                       tags::text AS tags, source_file_name, effective_date, status,
                       updated_by, created_at, updated_at
                FROM kb_document_chunk
                WHERE status = 'ACTIVE'
                ORDER BY id ASC
                """,
                this::mapChunkRow
        );
        Map<String, List<Map<String, Object>>> chunksByKb = new HashMap<>();
        for (Map<String, Object> c : allChunks) {
            chunksByKb.computeIfAbsent(String.valueOf(c.get("kbId")), k -> new ArrayList<>()).add(c);
        }

        List<Map<String, Object>> routedKbs = new ArrayList<>();
        List<Map<String, Object>> blockedKbs = new ArrayList<>();

        for (Map<String, Object> space : allSpaces) {
            String kbId = String.valueOf(space.get("kbId"));
            boolean authorized = Boolean.TRUE.equals(space.get("authorized"));

            Set<String> hitTerms = new LinkedHashSet<>();
            int spaceScore = scoreAndCollectTerms(
                    q, terms, hitTerms,
                    String.valueOf(space.get("kbName")),
                    String.valueOf(space.get("sceneDescription")),
                    String.valueOf(space.get("tags"))
            );

            List<Map<String, Object>> matchedChunks = new ArrayList<>();
            int bestChunkScore = 0;
            for (Map<String, Object> chunk : chunksByKb.getOrDefault(kbId, List.of())) {
                Set<String> chunkTerms = new LinkedHashSet<>();
                int cScore = scoreAndCollectTerms(
                        q, terms, chunkTerms,
                        String.valueOf(chunk.get("docTitle")),
                        String.valueOf(chunk.get("docRefNo")),
                        String.valueOf(chunk.get("content")),
                        String.valueOf(chunk.get("tags"))
                );
                if (cScore > 0) {
                    hitTerms.addAll(chunkTerms);
                    bestChunkScore = Math.max(bestChunkScore, cScore);
                    if (authorized) {
                        Map<String, Object> preview = new LinkedHashMap<>(chunk);
                        preview.put("score", cScore);
                        preview.put("matchedTerms", new ArrayList<>(chunkTerms));
                        matchedChunks.add(preview);
                    }
                }
            }

            int totalScore = spaceScore * 2 + bestChunkScore;
            if (totalScore <= 0) {
                continue;
            }

            matchedChunks.sort((a, b) -> Integer.compare(
                    ((Number) b.getOrDefault("score", 0)).intValue(),
                    ((Number) a.getOrDefault("score", 0)).intValue()
            ));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("kbId", kbId);
            item.put("kbName", space.get("kbName"));
            item.put("docType", space.get("docType"));
            item.put("industryDomain", space.get("industryDomain"));
            item.put("securityLevel", space.get("securityLevel"));
            item.put("sceneDescription", space.get("sceneDescription"));
            item.put("score", totalScore);
            item.put("matchedTerms", new ArrayList<>(hitTerms));
            item.put("authorized", authorized);

            if (authorized) {
                item.put("matchedChunks", matchedChunks.stream().limit(3).toList());
                routedKbs.add(item);
            } else {
                // 严格防泄漏：未授权知识库不返回切片内容
                item.put("matchedChunks", List.of());
                item.put("blockReason", "命中场景语义，但当前角色 [" + ctx.getRoleName() + "] 未获该库 KB-ACL 授权，已强制隔离");
                blockedKbs.add(item);
            }
        }

        routedKbs.sort((a, b) -> Integer.compare(((Number) b.get("score")).intValue(), ((Number) a.get("score")).intValue()));
        blockedKbs.sort((a, b) -> Integer.compare(((Number) b.get("score")).intValue(), ((Number) a.get("score")).intValue()));

        Set<String> routedIds = new LinkedHashSet<>();
        for (Map<String, Object> r : routedKbs) {
            routedIds.add(String.valueOf(r.get("kbId")));
        }

        List<Map<String, Object>> matchedRules = new ArrayList<>();
        if (!routedIds.isEmpty()) {
            List<Map<String, Object>> rules = jdbcTemplate.queryForList(
                    """
                    SELECT rule_code, rule_name, kb_id, doc_ref_no, original_text,
                           spel_expression, enforcement_level, bound_action_code, violation_message
                    FROM rule_definition
                    WHERE status = 'ACTIVE'
                    ORDER BY id ASC
                    """
            );
            for (Map<String, Object> r : rules) {
                String rKb = String.valueOf(r.get("kb_id"));
                if (!routedIds.contains(rKb)) continue;
                int rScore = scoreTextMatch(q, terms,
                        String.valueOf(r.get("rule_name")),
                        String.valueOf(r.get("original_text")),
                        String.valueOf(r.get("doc_ref_no")));
                Map<String, Object> rm = new LinkedHashMap<>();
                rm.put("ruleCode", r.get("rule_code"));
                rm.put("ruleName", r.get("rule_name"));
                rm.put("kbId", rKb);
                rm.put("docRefNo", r.get("doc_ref_no"));
                rm.put("originalText", r.get("original_text"));
                rm.put("spelExpression", r.get("spel_expression"));
                rm.put("enforcementLevel", r.get("enforcement_level"));
                rm.put("boundActionCode", r.get("bound_action_code"));
                rm.put("violationMessage", r.get("violation_message"));
                rm.put("score", rScore);
                matchedRules.add(rm);
            }
            matchedRules.sort((a, b) -> Integer.compare(((Number) b.get("score")).intValue(), ((Number) a.get("score")).intValue()));
        }

        long elapsedMs = Math.max(1, (System.nanoTime() - startNano) / 1_000_000);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("query", q);
        response.put("extractedTerms", terms);
        response.put("viewerUser", ctx.getDisplayName());
        response.put("viewerRole", ctx.getRoleName());
        response.put("routedKbs", routedKbs);
        response.put("blockedKbs", blockedKbs);
        response.put("matchedRules", matchedRules.stream().limit(5).toList());
        response.put("elapsedMs", elapsedMs);
        return response;
    }

    /**
     * 大模型驱动的智能体自主路由试算（流式 SSE）：
     * - 实时推送阶段状态与大模型思考过程（reasoning_content）；
     * - 严格执行零信任 KB-ACL 隔离：未授权机密库的正文切片绝不送入大模型，也绝不返回给前端；
     * - 当大模型未配置或解析异常时，无缝降级为确定性词项路由并标明降级原因。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> simulateRouteStream(
            String query,
            String preferredModel,
            UserContext ctx,
            StreamEventEmitter emitter
    ) {
        String q = requireStr(query, "请输入自然语言测试问句");
        long startMs = System.currentTimeMillis();
        String modelChoice = preferredModel;

        emitStage(emitter, "PREPARE", "正在装载知识库目录与角色 KB-ACL 权限上下文");

        List<Map<String, Object>> allSpaces = listCatalog(ctx, null, null, null, false, false);
        Map<String, Map<String, Object>> spaceById = new LinkedHashMap<>();
        Set<String> authorizedKbIds = new LinkedHashSet<>();
        for (Map<String, Object> sp : allSpaces) {
            String kbId = String.valueOf(sp.get("kbId"));
            spaceById.put(kbId, sp);
            if (Boolean.TRUE.equals(sp.get("authorized"))) {
                authorizedKbIds.add(kbId);
            }
        }

        // 仅加载已授权知识库的文档切片（严禁将未授权机密库正文送入大模型）
        List<Map<String, Object>> authorizedChunks = new ArrayList<>();
        Map<String, Map<String, Object>> authChunkByCode = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> authChunksByKb = new LinkedHashMap<>();
        if (!authorizedKbIds.isEmpty()) {
            List<Map<String, Object>> rows = jdbcTemplate.query(
                    """
                    SELECT id, chunk_code, kb_id, kb_name, doc_type, scene_description,
                           doc_title, doc_ref_no, content, security_level,
                           tags::text AS tags, source_file_name, effective_date, status,
                           updated_by, created_at, updated_at
                    FROM kb_document_chunk
                    WHERE status = 'ACTIVE'
                    ORDER BY id ASC
                    """,
                    this::mapChunkRow
            );
            for (Map<String, Object> c : rows) {
                String kbId = String.valueOf(c.get("kbId"));
                if (!authorizedKbIds.contains(kbId)) continue;
                authorizedChunks.add(c);
                authChunkByCode.put(String.valueOf(c.get("chunkCode")), c);
                authChunksByKb.computeIfAbsent(kbId, k -> new ArrayList<>()).add(c);
            }
        }

        // 加载已授权知识库关联的强制规章
        Map<String, Map<String, Object>> authRuleByCode = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> authRulesByKb = new LinkedHashMap<>();
        if (!authorizedKbIds.isEmpty()) {
            List<Map<String, Object>> rules = jdbcTemplate.queryForList(
                    """
                    SELECT rule_code, rule_name, kb_id, doc_ref_no, original_text,
                           spel_expression, enforcement_level, bound_action_code, violation_message
                    FROM rule_definition
                    WHERE status = 'ACTIVE'
                    ORDER BY id ASC
                    """
            );
            for (Map<String, Object> r : rules) {
                String rKb = String.valueOf(r.get("kb_id"));
                if (!authorizedKbIds.contains(rKb)) continue;
                Map<String, Object> rm = new LinkedHashMap<>();
                rm.put("ruleCode", r.get("rule_code"));
                rm.put("ruleName", r.get("rule_name"));
                rm.put("kbId", rKb);
                rm.put("docRefNo", r.get("doc_ref_no"));
                rm.put("originalText", r.get("original_text"));
                rm.put("spelExpression", r.get("spel_expression"));
                rm.put("enforcementLevel", r.get("enforcement_level"));
                rm.put("boundActionCode", r.get("bound_action_code"));
                rm.put("violationMessage", r.get("violation_message"));
                authRuleByCode.put(String.valueOf(r.get("rule_code")), rm);
                authRulesByKb.computeIfAbsent(rKb, k -> new ArrayList<>()).add(rm);
            }
        }

        // 预先运行确定性路由作为安全兜底基线（保证未授权机密库绝不漏拦，同时用于筛选候选切片避免无关内容刷屏）
        Map<String, Object> deterministicBaseline = simulateRoute(q, ctx);
        Set<String> candidateAuthKbIds = new LinkedHashSet<>();
        if (deterministicBaseline.get("routedKbs") instanceof List<?> baseRouted) {
            for (Object obj : baseRouted) {
                if (obj instanceof Map<?, ?> m) {
                    candidateAuthKbIds.add(String.valueOf(m.get("kbId")));
                    if (candidateAuthKbIds.size() >= 3) break;
                }
            }
        }

        String systemPrompt = buildRouteTestSystemPrompt();
        String userPrompt = buildRouteTestUserPrompt(q, ctx, allSpaces, authChunksByKb, authRulesByKb, candidateAuthKbIds, false);

        emitStage(emitter, "THINKING", llmClient.resolve(modelChoice).name() + " 正在推理提问意图与知识库路由");

        OpenAiCompatibleLlmClient.LlmResponse llmResp = invokeLlmStream(
                modelChoice, systemPrompt, userPrompt, "正在生成路由试算结构化结果", emitter
        );
        Optional<JsonNode> jsonOpt = llmResp.success() ? llmClient.parseJsonContent(llmResp.content()) : Optional.empty();
        String capturedReasoning = llmResp.reasoningContent() != null ? llmResp.reasoningContent().trim() : "";
        int totalTokens = llmResp.totalTokens();

        emitStage(emitter, "VERIFYING", "正在执行零信任 KB-ACL 边界核验与切片装载");

        List<String> queryTerms = extractQueryTerms(q);
        Map<String, Object> response;

        if (jsonOpt.isPresent()) {
            JsonNode root = jsonOpt.get();
            List<Map<String, Object>> routedKbs = new ArrayList<>();
            Map<String, Map<String, Object>> blockedByKbId = new LinkedHashMap<>();
            Set<String> seenRoutedIds = new LinkedHashSet<>();

            // 1. 解析大模型推荐的已授权路由库（服务端强制复核 KB-ACL，防止越权）
            if (root.has("routedKbs") && root.get("routedKbs").isArray()) {
                for (JsonNode node : root.get("routedKbs")) {
                    String kbId = node.path("kbId").asText("").trim().toUpperCase(Locale.ROOT);
                    Map<String, Object> space = spaceById.get(kbId);
                    if (space == null) continue;
                    int score = clampScore(node.path("score").asInt(80));
                    String reason = node.path("routeReason").asText("").trim();

                    if (!authorizedKbIds.contains(kbId)) {
                        // 零信任防御：大模型误放进 routedKbs 的未授权库，强制转入 blockedKbs 且剥离正文
                        Map<String, Object> blk = buildBlockedKbItem(
                                space, score,
                                reason.isBlank()
                                        ? "命中业务语义，但当前角色 [" + ctx.getRoleName() + "] 未获该库 KB-ACL 授权，已强制隔离"
                                        : reason + "（但当前角色 [" + ctx.getRoleName() + "] 未获 KB-ACL 授权，已强制隔离）"
                        );
                        blockedByKbId.putIfAbsent(kbId, blk);
                        continue;
                    }
                    if (!seenRoutedIds.add(kbId)) continue;

                    List<Map<String, Object>> matchedChunks = new ArrayList<>();
                    Set<String> pickedCodes = new LinkedHashSet<>();
                    if (node.has("matchedChunkCodes") && node.get("matchedChunkCodes").isArray()) {
                        for (JsonNode cc : node.get("matchedChunkCodes")) {
                            String code = cc.asText("").trim();
                            Map<String, Object> ch = authChunkByCode.get(code);
                            if (ch != null && kbId.equals(ch.get("kbId")) && pickedCodes.add(code)) {
                                Map<String, Object> copy = new LinkedHashMap<>(ch);
                                copy.put("score", score);
                                matchedChunks.add(copy);
                            }
                        }
                    }
                    if (matchedChunks.isEmpty()) {
                        // 自动补充该库最相关的前 2 条切片
                        List<Map<String, Object>> kbChunks = authChunksByKb.getOrDefault(kbId, List.of());
                        List<Map<String, Object>> scored = new ArrayList<>();
                        for (Map<String, Object> ch : kbChunks) {
                            int cs = scoreTextMatch(q, queryTerms,
                                    String.valueOf(ch.get("docTitle")),
                                    String.valueOf(ch.get("docRefNo")),
                                    String.valueOf(ch.get("content")),
                                    String.valueOf(ch.get("tags")));
                            Map<String, Object> copy = new LinkedHashMap<>(ch);
                            copy.put("score", cs);
                            scored.add(copy);
                        }
                        scored.sort((a, b) -> Integer.compare(((Number) b.get("score")).intValue(), ((Number) a.get("score")).intValue()));
                        matchedChunks.addAll(scored.stream().limit(2).toList());
                    }

                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("kbId", kbId);
                    item.put("kbName", space.get("kbName"));
                    item.put("docType", space.get("docType"));
                    item.put("industryDomain", space.get("industryDomain"));
                    item.put("securityLevel", space.get("securityLevel"));
                    item.put("sceneDescription", space.get("sceneDescription"));
                    item.put("score", score);
                    item.put("routeReason", reason.isBlank() ? "语义匹配该知识库适用场景" : reason);
                    item.put("authorized", true);
                    item.put("matchedChunks", matchedChunks.stream().limit(3).toList());
                    routedKbs.add(item);
                }
            }

            // 2. 解析大模型识别的未授权拦截库
            if (root.has("blockedKbs") && root.get("blockedKbs").isArray()) {
                for (JsonNode node : root.get("blockedKbs")) {
                    String kbId = node.path("kbId").asText("").trim().toUpperCase(Locale.ROOT);
                    Map<String, Object> space = spaceById.get(kbId);
                    if (space == null || authorizedKbIds.contains(kbId)) continue;
                    int score = clampScore(node.path("score").asInt(85));
                    String reason = node.path("blockReason").asText("").trim();
                    blockedByKbId.putIfAbsent(kbId, buildBlockedKbItem(
                            space, score,
                            reason.isBlank()
                                    ? "命中场景语义，但当前角色 [" + ctx.getRoleName() + "] 未获该库 KB-ACL 授权，已强制隔离"
                                    : reason
                    ));
                }
            }

            // 3. 安全护栏：合并确定性基线中命中的未授权机密库，防止模型漏判
            if (deterministicBaseline.get("blockedKbs") instanceof List<?> baseBlocked) {
                for (Object obj : baseBlocked) {
                    if (obj instanceof Map<?, ?> m) {
                        String kbId = String.valueOf(m.get("kbId"));
                        if (!blockedByKbId.containsKey(kbId) && spaceById.containsKey(kbId) && !authorizedKbIds.contains(kbId)) {
                            blockedByKbId.put(kbId, new LinkedHashMap<>((Map<String, Object>) m));
                        }
                    }
                }
            }

            List<Map<String, Object>> blockedKbs = new ArrayList<>(blockedByKbId.values());
            routedKbs.sort((a, b) -> Integer.compare(((Number) b.get("score")).intValue(), ((Number) a.get("score")).intValue()));
            blockedKbs.sort((a, b) -> Integer.compare(((Number) b.get("score")).intValue(), ((Number) a.get("score")).intValue()));

            // 4. 装载强制规章 Rules（仅限本次已授权命中的知识库）
            List<Map<String, Object>> matchedRules = new ArrayList<>();
            Set<String> seenRuleCodes = new LinkedHashSet<>();
            if (root.has("matchedRuleCodes") && root.get("matchedRuleCodes").isArray()) {
                for (JsonNode rc : root.get("matchedRuleCodes")) {
                    String code = rc.asText("").trim();
                    Map<String, Object> rm = authRuleByCode.get(code);
                    if (rm != null && seenRoutedIds.contains(String.valueOf(rm.get("kbId"))) && seenRuleCodes.add(code)) {
                        matchedRules.add(rm);
                    }
                }
            }
            for (String kbId : seenRoutedIds) {
                for (Map<String, Object> rm : authRulesByKb.getOrDefault(kbId, List.of())) {
                    String code = String.valueOf(rm.get("ruleCode"));
                    if (seenRuleCodes.add(code)) {
                        matchedRules.add(rm);
                    }
                }
            }

            List<String> extractedTerms = new ArrayList<>();
            if (root.has("extractedTerms") && root.get("extractedTerms").isArray()) {
                for (JsonNode t : root.get("extractedTerms")) {
                    String s = t.asText("").trim();
                    if (!s.isBlank()) extractedTerms.add(s);
                }
            }
            if (extractedTerms.isEmpty()) {
                extractedTerms = queryTerms.stream().limit(8).toList();
            }

            response = new LinkedHashMap<>();
            response.put("query", q);
            response.put("intentSummary", root.path("intentSummary").asText("").trim());
            response.put("suggestedAnswer", root.path("suggestedAnswer").asText("").trim());
            response.put("extractedTerms", extractedTerms);
            response.put("viewerUser", ctx.getDisplayName());
            response.put("viewerRole", ctx.getRoleName());
            response.put("routedKbs", routedKbs);
            response.put("blockedKbs", blockedKbs);
            response.put("matchedRules", matchedRules.stream().limit(5).toList());
            response.put("llmUsed", true);
            response.put("model", llmResp.model());
            response.put("totalTokens", totalTokens);
            response.put("elapsedMs", System.currentTimeMillis() - startMs);
            response.put("reasoningContent", trimToMax(capturedReasoning, 8000));
            response.put("llmError", null);
        } else {
            // 降级为确定性词项路由
            response = new LinkedHashMap<>(deterministicBaseline);
            response.put("intentSummary", "大模型暂不可用，已自动降级为确定性词项与 KB-ACL 规则路由");
            response.put("suggestedAnswer", "");
            response.put("llmUsed", false);
            response.put("model", "deterministic-fallback");
            response.put("totalTokens", totalTokens);
            response.put("elapsedMs", System.currentTimeMillis() - startMs);
            response.put("reasoningContent", trimToMax(capturedReasoning, 8000));
            response.put("llmError", llmResp.success()
                    ? "大模型未返回合法的路由结构化 JSON，已自动降级为确定性路由"
                    : llmResp.errorMessage());
        }

        if (emitter != null) {
            emitter.emit("done", response);
        }
        return response;
    }

    private Map<String, Object> buildBlockedKbItem(Map<String, Object> space, int score, String blockReason) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("kbId", space.get("kbId"));
        item.put("kbName", space.get("kbName"));
        item.put("docType", space.get("docType"));
        item.put("industryDomain", space.get("industryDomain"));
        item.put("securityLevel", space.get("securityLevel"));
        item.put("sceneDescription", space.get("sceneDescription"));
        item.put("score", score);
        item.put("authorized", false);
        item.put("matchedChunks", List.of());
        item.put("blockReason", blockReason);
        return item;
    }

    private OpenAiCompatibleLlmClient.LlmResponse invokeLlmStream(
            String model,
            String systemPrompt,
            String userPrompt,
            String generatingLabel,
            StreamEventEmitter emitter
    ) {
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
                            emitStage(emitter, "GENERATING", generatingLabel);
                        }
                        emitter.emit("content", Map.of("delta", cDelta));
                    }
            );
        }
        return llmClient.chatForExtraction(model, systemPrompt, userPrompt);
    }

    private void emitStage(StreamEventEmitter emitter, String stage, String label) {
        if (emitter != null) {
            emitter.emit("stage", Map.of("stage", stage, "label", label));
        }
    }

    private List<Map<String, Object>> loadIndustryDomains() {
        try {
            return jdbcTemplate.queryForList(
                    "SELECT domain_code, domain_name, description FROM sys_industry_domain WHERE status = 'ACTIVE' ORDER BY sort_order ASC, id ASC"
            );
        } catch (Exception e) {
            return List.of(
                    Map.of("domain_code", "TRANSIT", "domain_name", "智慧公交", "description", "公交运营调度与机务安全"),
                    Map.of("domain_code", "WATER", "domain_name", "智慧水务", "description", "供水泵站与管网调度"),
                    Map.of("domain_code", "GENERAL", "domain_name", "通用企业", "description", "行政财务与综合制度")
            );
        }
    }

    private String buildUploadClassifySystemPrompt() {
        return """
                你是「白泽」企业知识库治理架构师。你的任务是根据用户上传的制度/手册文档内容，判断它最适合归入哪一个现有知识库；如果所有现有知识库都明显不匹配，则建议新建一个知识库。

                你必须严格输出一个合法的 JSON 对象（不要使用 markdown 代码块包裹），字段定义如下：
                {
                  "matchMode": "EXISTING 或 CREATE_NEW",
                  "targetKbId": "当 matchMode=EXISTING 时填最匹配的已有 kbId；CREATE_NEW 时填建议的新 kbId（大写字母+下划线，如 KB_xxx）",
                  "confidence": 0到100之间的整数置信度,
                  "reason": "1~2句简洁中文分类理由，说明文档主题与目标知识库场景的匹配关系",
                  "summary": "1句话概括该上传文档的核心内容",
                  "suggestedDocRefNo": "从文档中识别出的红头文件文号，若无则返回空字符串",
                  "suggestedDocType": "RULES（强制规章/红线制度）或 SOP（操作手册/参考指南）",
                  "suggestedSecurityLevel": "PUBLIC 或 INTERNAL 或 CONFIDENTIAL",
                  "suggestedTags": ["2到4个简短中文标签"],
                  "alternativeKbIds": ["最多2个次优候选的已有 kbId"],
                  "suggestedNewKb": {
                    "kbId": "KB_XXX",
                    "kbName": "建议新建的知识库中文名",
                    "industryDomain": "行业域编码（从给定行业域中选择）",
                    "docType": "RULES 或 SOP",
                    "securityLevel": "PUBLIC 或 INTERNAL 或 CONFIDENTIAL",
                    "sceneDescription": "适用场景：说明员工询问哪些问题时智能体应路由到本库",
                    "tags": ["标签1", "标签2"]
                  }
                }
                优先匹配现有知识库，仅当现有知识库均无法覆盖该文档业务领域时才返回 CREATE_NEW。
                """;
    }

    private String buildUploadClassifyUserPrompt(
            String fileName,
            String extension,
            String extractedText,
            String hintKbId,
            List<Map<String, Object>> allSpaces,
            List<Map<String, Object>> domains
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("【待分类上传文件】\n");
        sb.append("文件名：").append(fileName).append("（格式：").append(extension).append("）\n");
        if (hintKbId != null && !hintKbId.isBlank()) {
            sb.append("用户当前所在知识库（仅供参考，请以文档实际内容为准）：").append(hintKbId).append("\n");
        }
        sb.append("文档正文节选：\n").append(trimToMax(extractedText, 4800)).append("\n\n");

        sb.append("【现有业务分类知识库目录】\n");
        for (Map<String, Object> sp : allSpaces) {
            sb.append("- ").append(sp.get("kbId"))
                    .append(" | 名称：").append(sp.get("kbName"))
                    .append(" | 行业域：").append(sp.get("industryDomain"))
                    .append(" | 类型：").append(sp.get("docType"))
                    .append(" | 密级：").append(sp.get("securityLevel"))
                    .append(" | 标签：").append(sp.get("tags"))
                    .append(" | 适用场景：").append(sp.get("sceneDescription"))
                    .append("\n");
        }

        sb.append("\n【可选行业域】\n");
        for (Map<String, Object> d : domains) {
            sb.append("- ").append(d.get("domain_code")).append("（").append(d.get("domain_name")).append("）\n");
        }

        sb.append("\n【输出约束】请全程使用简体中文简要思考（严格控制在300字以内，用3~5条简短中文要点分析文档主题、制度类型、密级以及与现有知识库的匹配度，严禁使用英文，严禁在思考过程中试写JSON片段），随后在正文直接输出一个完整、合法的JSON对象。\n");
        return sb.toString();
    }

    private Map<String, Object> buildClassificationResult(
            JsonNode root,
            String fileName,
            String extractedText,
            String hintKbId,
            List<Map<String, Object>> allSpaces,
            List<Map<String, Object>> domains,
            OpenAiCompatibleLlmClient.LlmResponse llmResp,
            String capturedReasoning,
            int totalTokens,
            long elapsedMs
    ) {
        Map<String, Map<String, Object>> spaceById = new LinkedHashMap<>();
        for (Map<String, Object> sp : allSpaces) {
            spaceById.put(String.valueOf(sp.get("kbId")), sp);
        }
        Set<String> validDomains = new LinkedHashSet<>();
        for (Map<String, Object> d : domains) {
            validDomains.add(String.valueOf(d.get("domain_code")).toUpperCase(Locale.ROOT));
        }
        String defaultDomain = validDomains.isEmpty() ? "GENERAL" : validDomains.iterator().next();

        Map<String, Object> res = new LinkedHashMap<>();
        if (root != null) {
            String rawMode = root.path("matchMode").asText("EXISTING").trim().toUpperCase(Locale.ROOT);
            String targetKbId = root.path("targetKbId").asText("").trim().toUpperCase(Locale.ROOT);
            boolean isCreateNew = "CREATE_NEW".equals(rawMode) || (!spaceById.containsKey(targetKbId) && root.has("suggestedNewKb"));

            if (!isCreateNew && !spaceById.containsKey(targetKbId)) {
                targetKbId = pickBestDeterministicKb(fileName, extractedText, hintKbId, allSpaces);
            }

            double rawConf = root.path("confidence").asDouble(88);
            int confidence = rawConf <= 1.0 ? (int) Math.round(rawConf * 100) : (int) Math.round(rawConf);
            confidence = Math.max(1, Math.min(100, confidence));

            List<String> suggestedTags = new ArrayList<>();
            if (root.has("suggestedTags") && root.get("suggestedTags").isArray()) {
                for (JsonNode t : root.get("suggestedTags")) {
                    String s = t.asText("").trim();
                    if (!s.isBlank()) suggestedTags.add(s);
                }
            }
            List<String> altKbIds = new ArrayList<>();
            if (root.has("alternativeKbIds") && root.get("alternativeKbIds").isArray()) {
                for (JsonNode a : root.get("alternativeKbIds")) {
                    String id = a.asText("").trim().toUpperCase(Locale.ROOT);
                    if (spaceById.containsKey(id) && !id.equals(targetKbId)) {
                        altKbIds.add(id);
                    }
                }
            }

            Map<String, Object> suggestedNewKb = new LinkedHashMap<>();
            JsonNode nk = root.path("suggestedNewKb");
            String nkId = nk.path("kbId").asText("").trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_\\-]", "_");
            if (nkId.length() < 3) {
                nkId = "KB_AUTO_" + UUID.randomUUID().toString().substring(0, 4).toUpperCase(Locale.ROOT);
            }
            String nkDomain = nk.path("industryDomain").asText(defaultDomain).trim().toUpperCase(Locale.ROOT);
            if (!validDomains.isEmpty() && !validDomains.contains(nkDomain)) {
                nkDomain = defaultDomain;
            }
            suggestedNewKb.put("kbId", nkId);
            suggestedNewKb.put("kbName", strOr(nk.path("kbName").asText(""), fileName.replaceFirst("\\.[^.]+$", "") + "知识库"));
            suggestedNewKb.put("industryDomain", nkDomain);
            suggestedNewKb.put("docType", normalizeDocType(nk.path("docType").asText(root.path("suggestedDocType").asText("RULES"))));
            suggestedNewKb.put("securityLevel", normalizeSecurityLevel(nk.path("securityLevel").asText(root.path("suggestedSecurityLevel").asText("INTERNAL"))));
            suggestedNewKb.put("sceneDescription", strOr(nk.path("sceneDescription").asText(""), "适用场景：" + fileName.replaceFirst("\\.[^.]+$", "")));
            List<String> nkTags = new ArrayList<>();
            if (nk.has("tags") && nk.get("tags").isArray()) {
                for (JsonNode t : nk.get("tags")) {
                    if (!t.asText("").isBlank()) nkTags.add(t.asText("").trim());
                }
            }
            suggestedNewKb.put("tags", nkTags.isEmpty() ? suggestedTags : nkTags);

            res.put("matchMode", isCreateNew ? "CREATE_NEW" : "EXISTING");
            res.put("targetKbId", isCreateNew ? nkId : targetKbId);
            res.put("targetKbName", isCreateNew ? suggestedNewKb.get("kbName") : spaceById.get(targetKbId).get("kbName"));
            res.put("confidence", confidence);
            res.put("reason", strOr(root.path("reason").asText(""), "大模型已根据文档主题与业务场景完成分类匹配"));
            res.put("summary", strOr(root.path("summary").asText(""), trimToMax(extractedText, 120)));
            res.put("suggestedDocRefNo", root.path("suggestedDocRefNo").asText("").trim());
            res.put("suggestedDocType", normalizeDocType(root.path("suggestedDocType").asText("RULES")));
            res.put("suggestedSecurityLevel", normalizeSecurityLevel(root.path("suggestedSecurityLevel").asText("INTERNAL")));
            res.put("suggestedTags", suggestedTags);
            res.put("alternativeKbIds", altKbIds);
            res.put("suggestedNewKb", suggestedNewKb);
            res.put("llmUsed", true);
            res.put("model", llmResp.model());
            res.put("totalTokens", totalTokens);
            res.put("elapsedMs", elapsedMs);
            res.put("reasoningContent", trimToMax(capturedReasoning, 8000));
            res.put("llmError", null);
        } else {
            // 降级为确定性词项匹配分类
            String bestKbId = pickBestDeterministicKb(fileName, extractedText, hintKbId, allSpaces);
            Map<String, Object> bestSpace = spaceById.get(bestKbId);
            res.put("matchMode", "EXISTING");
            res.put("targetKbId", bestKbId);
            res.put("targetKbName", bestSpace != null ? bestSpace.get("kbName") : bestKbId);
            res.put("confidence", 72);
            res.put("reason", "大模型暂不可用，已基于文档关键词与知识库场景描述自动推荐最匹配分类，请人工确认后保存");
            res.put("summary", trimToMax(extractedText, 120));
            res.put("suggestedDocRefNo", "");
            res.put("suggestedDocType", bestSpace != null ? bestSpace.get("docType") : "RULES");
            res.put("suggestedSecurityLevel", bestSpace != null ? bestSpace.get("securityLevel") : "INTERNAL");
            res.put("suggestedTags", List.of("自动分类"));
            res.put("alternativeKbIds", List.of());
            res.put("suggestedNewKb", Map.of(
                    "kbId", "KB_AUTO_" + UUID.randomUUID().toString().substring(0, 4).toUpperCase(Locale.ROOT),
                    "kbName", fileName.replaceFirst("\\.[^.]+$", "") + "知识库",
                    "industryDomain", defaultDomain,
                    "docType", "RULES",
                    "securityLevel", "INTERNAL",
                    "sceneDescription", "适用场景：" + fileName.replaceFirst("\\.[^.]+$", ""),
                    "tags", List.of("自动分类")
            ));
            res.put("llmUsed", false);
            res.put("model", "deterministic-fallback");
            res.put("totalTokens", totalTokens);
            res.put("elapsedMs", elapsedMs);
            res.put("reasoningContent", trimToMax(capturedReasoning, 8000));
            res.put("llmError", llmResp.success()
                    ? "大模型未返回合法分类 JSON，已降级为关键词匹配推荐"
                    : llmResp.errorMessage());
        }
        return res;
    }

    private String pickBestDeterministicKb(
            String fileName, String extractedText, String hintKbId, List<Map<String, Object>> allSpaces
    ) {
        if (allSpaces.isEmpty()) {
            return hintKbId != null && !hintKbId.isBlank() ? hintKbId : "KB_BUS_SAFE";
        }
        String sample = fileName + " " + trimToMax(extractedText, 1200);
        List<String> terms = extractQueryTerms(sample);
        String bestKbId = String.valueOf(allSpaces.get(0).get("kbId"));
        int bestScore = -1;
        for (Map<String, Object> sp : allSpaces) {
            int score = scoreTextMatch(
                    fileName, terms,
                    String.valueOf(sp.get("kbName")),
                    String.valueOf(sp.get("sceneDescription")),
                    String.valueOf(sp.get("tags"))
            );
            if (score > bestScore) {
                bestScore = score;
                bestKbId = String.valueOf(sp.get("kbId"));
            }
        }
        if (bestScore <= 0 && hintKbId != null && !hintKbId.isBlank()) {
            String hint = hintKbId.trim().toUpperCase(Locale.ROOT);
            for (Map<String, Object> sp : allSpaces) {
                if (hint.equals(sp.get("kbId"))) return hint;
            }
        }
        return bestKbId;
    }

    private String buildRouteTestSystemPrompt() {
        return """
                你是「白泽」企业级智能体知识库路由引擎。你的任务是根据一线员工的自然语言提问，结合用户角色权限（KB-ACL），判断应路由检索哪些【已授权知识库】及切片、挂载哪些【强制规章】，并识别哪些【未授权机密知识库】虽然命中提问意图但必须被 KB-ACL 强制拦截。

                安全铁律：
                1. 仅允许从【已授权知识库】中返回 routedKbs、matchedChunkCodes 与 matchedRuleCodes；
                2. 若提问语义命中了【未授权知识库（仅元数据可见）】，必须将其放入 blockedKbs，并说明拦截原因，绝不能编造或猜测机密库内容；
                3. 严格输出一个合法的 JSON 对象（不要使用 markdown 代码块包裹），字段如下：
                {
                  "intentSummary": "1句话概括员工提问的核心业务意图",
                  "extractedTerms": ["3到6个核心检索词"],
                  "routedKbs": [
                    {
                      "kbId": "已授权的 kbId",
                      "score": 1到100的相关度整数,
                      "routeReason": "1句简明中文说明为什么路由到该库",
                      "matchedChunkCodes": ["该库下最相关的1到3个 chunkCode"]
                    }
                  ],
                  "blockedKbs": [
                    {
                      "kbId": "未授权的 kbId",
                      "score": 1到100的语义相关度整数,
                      "blockReason": "说明命中该机密/受限库语义，但因当前角色未获 KB-ACL 授权已被强制隔离"
                    }
                  ],
                  "matchedRuleCodes": ["已授权路由库中与问题最相关的 ruleCode 列表"],
                  "suggestedAnswer": "基于已授权切片与规章给出的简明回答（若仅命中未授权库，明确提示当前身份无权查阅该机密知识库）"
                }
                """;
    }

    private String buildRouteTestUserPrompt(
            String query,
            UserContext ctx,
            List<Map<String, Object>> allSpaces,
            Map<String, List<Map<String, Object>>> authChunksByKb,
            Map<String, List<Map<String, Object>>> authRulesByKb,
            Set<String> candidateAuthKbIds,
            boolean compactMetadataOnly
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("【当前提问身份】").append(ctx.getDisplayName())
                .append("（角色：").append(ctx.getRoleName()).append(" / ").append(ctx.getRoleCode()).append("）\n");
        sb.append("【员工自然语言提问】").append(query).append("\n\n");

        sb.append("【一、当前角色已授权知识库（可路由与检索）】\n");
        boolean hasAuth = false;
        for (Map<String, Object> sp : allSpaces) {
            if (!Boolean.TRUE.equals(sp.get("authorized"))) continue;
            hasAuth = true;
            String kbId = String.valueOf(sp.get("kbId"));
            sb.append("- ").append(kbId)
                    .append(" | ").append(sp.get("kbName"))
                    .append(" | 类型:").append(sp.get("docType"))
                    .append(" | 场景:").append(sp.get("sceneDescription"))
                    .append(" | 标签:").append(sp.get("tags")).append("\n");

            boolean includeDetails = !compactMetadataOnly
                    && (candidateAuthKbIds.isEmpty() ? !"CONFIDENTIAL".equals(sp.get("securityLevel")) : candidateAuthKbIds.contains(kbId));
            if (includeDetails) {
                List<Map<String, Object>> chunks = authChunksByKb.getOrDefault(kbId, List.of());
                int limit = Math.min(chunks.size(), 4);
                for (int i = 0; i < limit; i++) {
                    Map<String, Object> ch = chunks.get(i);
                    sb.append("  * 切片 ").append(ch.get("chunkCode"))
                            .append("《").append(ch.get("docTitle")).append("》")
                            .append("：").append(trimToMax(String.valueOf(ch.get("content")), 120)).append("\n");
                }
                List<Map<String, Object>> rules = authRulesByKb.getOrDefault(kbId, List.of());
                for (Map<String, Object> r : rules) {
                    sb.append("  ! 规章 ").append(r.get("ruleCode"))
                            .append("《").append(r.get("ruleName")).append("》：")
                            .append(trimToMax(String.valueOf(r.get("originalText")), 90)).append("\n");
                }
            }
        }
        if (!hasAuth) {
            sb.append("（当前角色暂无已授权知识库）\n");
        }

        sb.append("\n【二、当前角色未授权知识库（仅目录元数据，命中语义时须拦截）】\n");
        boolean hasUnauth = false;
        for (Map<String, Object> sp : allSpaces) {
            if (Boolean.TRUE.equals(sp.get("authorized"))) continue;
            hasUnauth = true;
            sb.append("- ").append(sp.get("kbId"))
                    .append(" | ").append(sp.get("kbName"))
                    .append(" | 场景:").append(sp.get("sceneDescription"))
                    .append(" | 标签:").append(sp.get("tags")).append("\n");
        }
        if (!hasUnauth) {
            sb.append("（无未授权知识库，当前身份拥有全库访问权限）\n");
        }

        sb.append("\n【输出约束】请全程使用简体中文简要思考（严格控制在300字以内，用3~5条简短中文要点分析提问意图、命中的授权知识库与规章以及需被 KB-ACL 拦截的未授权库，严禁使用英文，严禁在思考过程中试写JSON片段），随后在正文直接输出一个完整、合法的JSON对象。\n");
        return sb.toString();
    }

    private void cleanupExpiredUploadSessions() {
        long cutoff = System.currentTimeMillis() - 30L * 60L * 1000L;
        uploadSessionCache.entrySet().removeIf(e -> e.getValue().createdAtMs() < cutoff);
    }

    private int clampScore(int score) {
        return Math.max(1, Math.min(100, score));
    }

    private String trimToMax(String text, int maxLen) {
        if (text == null) return "";
        String t = text.trim();
        return t.length() <= maxLen ? t : t.substring(0, maxLen) + "…";
    }

    public boolean canManageKb(UserContext ctx) {
        if (ctx == null) return false;
        if (ctx.hasRole("CONFIG_ADMIN")) return true;
        List<String> menus = ctx.getAllowedMenus();
        return menus != null && (menus.contains("iam") || menus.contains("ontology") || menus.contains("extraction"));
    }

    public void assertManagePermission(UserContext ctx) {
        if (ctx.isSodReadonly() || !canManageKb(ctx)) {
            throw new BizException(
                    ErrorCode.PERM_MENU_DENIED,
                    "越权拦截：仅数智配置管理员或具备治理权限的角色可执行知识库与规章配置变更"
            );
        }
    }

    private boolean isAuthorized(UserContext ctx, String kbId) {
        return ctx.hasAllScope(ctx.getAllowedKbIds()) || ctx.getAllowedKbIds().contains(kbId);
    }

    private void syncSpaceRolesInternal(String kbId, List<String> targetRoleCodes) {
        Set<String> targetSet = new LinkedHashSet<>(targetRoleCodes);
        List<Map<String, Object>> roles = jdbcTemplate.queryForList(
                "SELECT role_code, default_kb_ids::text AS default_kb_ids FROM sys_role"
        );
        for (Map<String, Object> role : roles) {
            String roleCode = String.valueOf(role.get("role_code"));
            List<String> current = new ArrayList<>(parseStringList((String) role.get("default_kb_ids")));
            if (current.contains("ALL")) {
                continue;
            }
            boolean hasKb = current.contains(kbId);
            boolean shouldHave = targetSet.contains(roleCode);
            if (shouldHave && !hasKb) {
                current.add(kbId);
                jdbcTemplate.update(
                        "UPDATE sys_role SET default_kb_ids = ?::jsonb, updated_at = NOW() WHERE role_code = ?",
                        toJson(current), roleCode
                );
            } else if (!shouldHave && hasKb) {
                current.remove(kbId);
                jdbcTemplate.update(
                        "UPDATE sys_role SET default_kb_ids = ?::jsonb, updated_at = NOW() WHERE role_code = ?",
                        toJson(current), roleCode
                );
            }
        }
    }

    private Map<String, List<String>> loadAuthorizedRolesByKb() {
        Map<String, List<String>> map = new HashMap<>();
        List<Map<String, Object>> roles = jdbcTemplate.queryForList(
                "SELECT role_code, default_kb_ids::text AS default_kb_ids FROM sys_role WHERE status = 'ACTIVE' ORDER BY id ASC"
        );
        List<String> allKbIds = jdbcTemplate.queryForList("SELECT kb_id FROM kb_space", String.class);
        for (Map<String, Object> r : roles) {
            String roleCode = String.valueOf(r.get("role_code"));
            List<String> kbIds = parseStringList((String) r.get("default_kb_ids"));
            if (kbIds.contains("ALL")) {
                for (String k : allKbIds) {
                    map.computeIfAbsent(k, x -> new ArrayList<>()).add(roleCode);
                }
            } else {
                for (String k : kbIds) {
                    map.computeIfAbsent(k, x -> new ArrayList<>()).add(roleCode);
                }
            }
        }
        return map;
    }

    private Map<String, Long> loadCounts(String sql) {
        Map<String, Long> counts = new HashMap<>();
        jdbcTemplate.query(sql, rs -> {
            counts.put(rs.getString(1), rs.getLong(2));
        });
        return counts;
    }

    private Map<String, Object> findChunkByCode(String chunkCode) {
        List<Map<String, Object>> rows = jdbcTemplate.query(
                """
                SELECT id, chunk_code, kb_id, kb_name, doc_type, scene_description,
                       doc_title, doc_ref_no, content, security_level,
                       tags::text AS tags, source_file_name, effective_date, status,
                       updated_by, created_at, updated_at
                FROM kb_document_chunk
                WHERE chunk_code = ?
                """,
                this::mapChunkRow,
                chunkCode.trim()
        );
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到知识库文档切片: " + chunkCode);
        }
        return rows.get(0);
    }

    private Map<String, Object> mapChunkRow(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", rs.getLong("id"));
        row.put("chunkCode", rs.getString("chunk_code"));
        row.put("kbId", rs.getString("kb_id"));
        row.put("kbName", rs.getString("kb_name"));
        row.put("docType", rs.getString("doc_type"));
        row.put("sceneDescription", rs.getString("scene_description"));
        row.put("docTitle", rs.getString("doc_title"));
        row.put("docRefNo", rs.getString("doc_ref_no") != null ? rs.getString("doc_ref_no") : "");
        row.put("content", rs.getString("content"));
        row.put("securityLevel", rs.getString("security_level"));
        row.put("tags", parseStringList(rs.getString("tags")));
        row.put("sourceFileName", rs.getString("source_file_name"));
        row.put("effectiveDate", rs.getString("effective_date"));
        row.put("status", rs.getString("status"));
        row.put("updatedBy", rs.getString("updated_by"));
        Timestamp updatedAt = rs.getTimestamp("updated_at");
        row.put("updatedAt", updatedAt != null ? updatedAt.toInstant().toString() : null);
        return row;
    }

    private List<String> splitIntoChunks(String text) {
        String normalized = text.replace("\r\n", "\n").trim();
        if (normalized.length() <= 900) {
            return List.of(normalized);
        }
        List<String> rawParts = new ArrayList<>();
        Matcher m = ARTICLE_HEADING.matcher(normalized);
        List<Integer> splitPoints = new ArrayList<>();
        while (m.find()) {
            if (m.start() > 0) {
                splitPoints.add(m.start());
            }
        }
        if (splitPoints.size() >= 2) {
            int prev = 0;
            for (int pos : splitPoints) {
                String seg = normalized.substring(prev, pos).trim();
                if (!seg.isBlank()) rawParts.add(seg);
                prev = pos;
            }
            String tail = normalized.substring(prev).trim();
            if (!tail.isBlank()) rawParts.add(tail);
        } else {
            for (String para : normalized.split("\n{2,}")) {
                if (!para.isBlank()) rawParts.add(para.trim());
            }
        }

        List<String> merged = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (String part : rawParts) {
            if (buf.length() + part.length() > 900 && buf.length() > 150) {
                merged.add(buf.toString().trim());
                buf.setLength(0);
            }
            if (buf.length() > 0) buf.append("\n\n");
            buf.append(part);
            if (merged.size() >= 11) {
                break;
            }
        }
        if (buf.length() > 0) {
            merged.add(buf.toString().trim());
        }
        return merged.isEmpty() ? List.of(normalized.substring(0, Math.min(normalized.length(), 1500))) : merged;
    }

    private String extractSegmentTitle(String segment, String fallback) {
        String firstLine = segment.split("\n")[0].replaceAll("^#+\\s*", "").trim();
        if (firstLine.length() >= 4 && firstLine.length() <= 48) {
            return firstLine;
        }
        return fallback;
    }

    private List<String> extractQueryTerms(String query) {
        LinkedHashSet<String> terms = new LinkedHashSet<>();
        String cleaned = query.trim();
        for (String part : TOKEN_SPLIT.split(cleaned)) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            if (p.length() >= 2 && p.length() <= 16) {
                terms.add(p);
            }
            // 提取英文/数字组合（如 SOC、0.28MPa、HVIL、55、25cm）
            Matcher alpha = Pattern.compile("[A-Za-z0-9.]+").matcher(p);
            while (alpha.find()) {
                String tok = alpha.group();
                if (tok.length() >= 2) terms.add(tok);
            }
            // 对较长中文句段切取 2 字与 3 字滑动片段，提升中文自然语言召回率
            String chineseOnly = p.replaceAll("[^\\u4e00-\\u9fa5]", "");
            if (chineseOnly.length() >= 2) {
                int maxLen = Math.min(chineseOnly.length(), 28);
                for (int i = 0; i < maxLen - 1; i++) {
                    String bi = chineseOnly.substring(i, i + 2);
                    if (!isStopBiGram(bi)) {
                        terms.add(bi);
                    }
                }
            }
        }
        return new ArrayList<>(terms);
    }

    private boolean isStopBiGram(String s) {
        return Set.of("怎么", "什么", "如何", "是否", "可以", "需要", "应该", "我们", "当前", "这个", "那个", "请问", "一下", "进行", "处理", "办法").contains(s);
    }

    private int scoreTextMatch(String fullQuery, List<String> terms, String... fields) {
        return scoreAndCollectTerms(fullQuery, terms, new LinkedHashSet<>(), fields);
    }

    private int scoreAndCollectTerms(String fullQuery, List<String> terms, Set<String> hitTerms, String... fields) {
        String joined = String.join(" ", Arrays.stream(fields).filter(Objects::nonNull).toList()).toLowerCase(Locale.ROOT);
        if (joined.isBlank()) return 0;
        int score = 0;
        String qLower = fullQuery.trim().toLowerCase(Locale.ROOT);
        if (qLower.length() >= 2 && joined.contains(qLower)) {
            score += 12;
            hitTerms.add(fullQuery.trim());
        }
        for (String term : terms) {
            String tl = term.toLowerCase(Locale.ROOT);
            if (joined.contains(tl)) {
                score += tl.length() >= 4 ? 5 : 3;
                hitTerms.add(term);
            }
        }
        return score;
    }

    private String requireKbCode(Object val) {
        String s = requireStr(val, "知识库编码不能为空").toUpperCase(Locale.ROOT);
        if (!s.matches("^[A-Z0-9_\\-]{2,64}$")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "知识库编码仅支持 2-64 位大写字母、数字、下划线或短横线");
        }
        return s;
    }

    private String normalizeCode(String code) {
        return requireStr(code, "知识库编码不能为空").toUpperCase(Locale.ROOT);
    }

    private String normalizeDocType(Object val) {
        String s = strOr(val, "SOP").toUpperCase(Locale.ROOT);
        return VALID_DOC_TYPES.contains(s) ? s : "SOP";
    }

    private String normalizeSecurityLevel(Object val) {
        String s = strOr(val, "INTERNAL").toUpperCase(Locale.ROOT);
        return VALID_SECURITY_LEVELS.contains(s) ? s : "INTERNAL";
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
        if (val instanceof String s && !s.isBlank()) {
            LinkedHashSet<String> set = new LinkedHashSet<>();
            for (String p : s.split("[,，\\s]+")) {
                if (!p.trim().isEmpty()) set.add(p.trim());
            }
            return new ArrayList<>(set);
        }
        return Collections.emptyList();
    }

    private List<String> parseStringList(String json) {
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
