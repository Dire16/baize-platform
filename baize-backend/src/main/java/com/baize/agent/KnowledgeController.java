package com.baize.agent;

import com.baize.common.ApiResponse;
import com.baize.knowledge.KnowledgeBaseService;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 业务分类知识库、文档切片与 KB-ACL 授权管理接口。
 */
@RestController
@RequestMapping("/api/kb")
@RequiredArgsConstructor
public class KnowledgeController {

    private final KnowledgeBaseService knowledgeBaseService;

    /** 返回知识库目录并标注当前用户是否有权访问、文档切片数、绑定规章数与授权角色 */
    @GetMapping("/catalog")
    public ApiResponse<List<Map<String, Object>>> catalog(
            @RequestParam(required = false) String industryDomain,
            @RequestParam(required = false) String docType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean onlyAuthorized,
            @RequestParam(defaultValue = "false") boolean includeArchived
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.listCatalog(ctx, industryDomain, docType, keyword, onlyAuthorized, includeArchived));
    }

    /** 查询单个知识库详情 */
    @GetMapping("/spaces/{kbId}")
    public ApiResponse<Map<String, Object>> getSpace(@PathVariable String kbId) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.getSpace(kbId, ctx));
    }

    /** 新建业务分类知识库（管理员） */
    @PostMapping("/spaces")
    public ApiResponse<Map<String, Object>> createSpace(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.createSpace(payload, ctx));
    }

    /** 更新业务分类知识库（管理员） */
    @PutMapping("/spaces/{kbId}")
    public ApiResponse<Map<String, Object>> updateSpace(
            @PathVariable String kbId,
            @RequestBody Map<String, Object> payload
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.updateSpace(kbId, payload, ctx));
    }

    /** 删除业务分类知识库（管理员） */
    @DeleteMapping("/spaces/{kbId}")
    public ApiResponse<Map<String, Object>> deleteSpace(@PathVariable String kbId) {
        UserContext ctx = UserContextHolder.require();
        knowledgeBaseService.deleteSpace(kbId, ctx);
        return ApiResponse.ok(Map.of("deleted", true, "kbId", kbId));
    }

    /** 知识库反向勾选授权角色（同步至 sys_role.default_kb_ids，立即驱动 KB-ACL） */
    @PutMapping("/spaces/{kbId}/roles")
    @SuppressWarnings("unchecked")
    public ApiResponse<Map<String, Object>> syncRoles(
            @PathVariable String kbId,
            @RequestBody Map<String, Object> payload
    ) {
        UserContext ctx = UserContextHolder.require();
        List<String> roleCodes = payload.get("roleCodes") instanceof List<?> list
                ? list.stream().map(String::valueOf).toList()
                : List.of();
        return ApiResponse.ok(knowledgeBaseService.syncSpaceRoles(kbId, roleCodes, ctx));
    }

    /** 按知识库编码检索内容（未授权直接触发 KB_BUSINESS_AUTH_DENIED 403 红牌拦截） */
    @GetMapping("/search")
    public ApiResponse<List<Map<String, Object>>> search(
            @RequestParam String kbId,
            @RequestParam(required = false) String keyword
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.searchChunks(kbId, keyword, ctx));
    }

    /** 跨授权知识库全文关键词检索 */
    @GetMapping("/query")
    public ApiResponse<List<Map<String, Object>>> queryAuthorized(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String industryDomain
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.queryAuthorizedChunks(keyword, industryDomain, ctx));
    }

    /** 获取指定知识库下的文档切片列表（强制 KB-ACL 鉴权） */
    @GetMapping("/spaces/{kbId}/chunks")
    public ApiResponse<List<Map<String, Object>>> listChunks(
            @PathVariable String kbId,
            @RequestParam(required = false) String keyword
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.searchChunks(kbId, keyword, ctx));
    }

    /** 新增文档切片（管理员） */
    @PostMapping("/spaces/{kbId}/chunks")
    public ApiResponse<Map<String, Object>> createChunk(
            @PathVariable String kbId,
            @RequestBody Map<String, Object> payload
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.createChunk(kbId, payload, ctx));
    }

    /** 上传 PDF/DOCX/TXT/MD/表格 制度文件并自动切分入库（管理员） */
    @PostMapping("/spaces/{kbId}/upload")
    public ApiResponse<Map<String, Object>> uploadFile(
            @PathVariable String kbId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String docRefNo,
            @RequestParam(required = false) String effectiveDate,
            @RequestParam(defaultValue = "true") boolean autoSplit
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.uploadDocumentToKb(kbId, file, docRefNo, effectiveDate, autoSplit, ctx));
    }

    /** 编辑文档切片（管理员） */
    @PutMapping("/chunks/{chunkCode}")
    public ApiResponse<Map<String, Object>> updateChunk(
            @PathVariable String chunkCode,
            @RequestBody Map<String, Object> payload
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.updateChunk(chunkCode, payload, ctx));
    }

    /** 删除文档切片（管理员） */
    @DeleteMapping("/chunks/{chunkCode}")
    public ApiResponse<Map<String, Object>> deleteChunk(@PathVariable String chunkCode) {
        UserContext ctx = UserContextHolder.require();
        knowledgeBaseService.deleteChunk(chunkCode, ctx);
        return ApiResponse.ok(Map.of("deleted", true, "chunkCode", chunkCode));
    }

    /** 智能体自主路由试算（展示当前身份下命中的授权知识库、规章与被 KB-ACL 隔离的机密库） */
    @PostMapping("/route-test")
    public ApiResponse<Map<String, Object>> routeTest(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        String query = payload != null && payload.get("query") != null ? String.valueOf(payload.get("query")) : "";
        return ApiResponse.ok(knowledgeBaseService.simulateRoute(query, ctx));
    }
}
