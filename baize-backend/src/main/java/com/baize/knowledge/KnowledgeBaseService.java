package com.baize.knowledge;

import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.extraction.MaterialParserService;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.fasterxml.jackson.core.type.TypeReference;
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

    public boolean canManageKb(UserContext ctx) {
        if (ctx == null) return false;
        if (ctx.hasRole("CONFIG_ADMIN")) return true;
        List<String> menus = ctx.getAllowedMenus();
        return menus != null && (menus.contains("iam") || menus.contains("ontology") || menus.contains("extraction"));
    }

    public void assertManagePermission(UserContext ctx) {
        if (!canManageKb(ctx)) {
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
