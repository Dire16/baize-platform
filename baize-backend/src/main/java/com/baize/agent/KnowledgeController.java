package com.baize.agent;

import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分类知识库与 KB-ACL 路由检索接口（第 1 周权限拦截验证）。
 */
@RestController
@RequestMapping("/api/kb")
@RequiredArgsConstructor
public class KnowledgeController {

    private final JdbcTemplate jdbcTemplate;
    private final FourDimPermissionGuard permissionGuard;

    /** 返回知识库目录并标注当前用户是否有权访问 */
    @GetMapping("/catalog")
    public ApiResponse<List<Map<String, Object>>> catalog() {
        UserContext ctx = UserContextHolder.require();
        List<Map<String, Object>> list = jdbcTemplate.query(
                """
                SELECT DISTINCT kb_id, kb_name, doc_type, scene_description, security_level
                FROM kb_document_chunk
                ORDER BY kb_id ASC
                """,
                (rs, rowNum) -> {
                    String kbId = rs.getString("kb_id");
                    boolean authorized = ctx.hasAllScope(ctx.getAllowedKbIds()) || ctx.getAllowedKbIds().contains(kbId);
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("kbId", kbId);
                    row.put("kbName", rs.getString("kb_name"));
                    row.put("docType", rs.getString("doc_type"));
                    row.put("sceneDescription", rs.getString("scene_description"));
                    row.put("securityLevel", rs.getString("security_level"));
                    row.put("authorized", authorized);
                    return row;
                }
        );
        return ApiResponse.ok(list);
    }

    /** 按知识库编码检索内容（未授权直接触发 KB_BUSINESS_AUTH_DENIED 红牌拦截） */
    @GetMapping("/search")
    public ApiResponse<List<Map<String, Object>>> search(@RequestParam String kbId) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertKbAccess(ctx, kbId);
        List<Map<String, Object>> chunks = jdbcTemplate.query(
                """
                SELECT chunk_code, kb_id, kb_name, doc_type, doc_title, doc_ref_no, content, security_level
                FROM kb_document_chunk
                WHERE kb_id = ?
                ORDER BY id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("chunkCode", rs.getString("chunk_code"));
                    row.put("kbId", rs.getString("kb_id"));
                    row.put("kbName", rs.getString("kb_name"));
                    row.put("docType", rs.getString("doc_type"));
                    row.put("docTitle", rs.getString("doc_title"));
                    row.put("docRefNo", rs.getString("doc_ref_no"));
                    row.put("content", rs.getString("content"));
                    row.put("securityLevel", rs.getString("security_level"));
                    return row;
                },
                kbId
        );
        return ApiResponse.ok(chunks);
    }
}
