package com.baize.agent;

import com.baize.common.ApiResponse;
import com.baize.common.BizException;
import com.baize.knowledge.KnowledgeBaseService;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 业务分类知识库、文档切片与 KB-ACL 授权管理接口。
 */
@Slf4j
@RestController
@RequestMapping("/api/kb")
@RequiredArgsConstructor
public class KnowledgeController {

    private final KnowledgeBaseService knowledgeBaseService;
    private final ObjectMapper objectMapper;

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

    /** AI 智能上传分类（SSE 流式推送思考过程与分类建议，不直接落库，等待用户确认保存） */
    @PostMapping(
            value = "/upload-classify-stream",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public void uploadClassifyStream(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String model,
            @RequestParam(required = false) String reasoningEffort,
            @RequestParam(required = false) String hintKbId,
            HttpServletResponse response
    ) throws IOException {
        UserContext ctx = UserContextHolder.require();
        knowledgeBaseService.assertManagePermission(ctx);

        KnowledgeBaseService.StreamEventEmitter emitter = prepareSseResponse(response);
        try {
            knowledgeBaseService.classifyUploadedDocumentStream(file, ModelRegistry.selection(model,reasoningEffort), hintKbId, ctx, emitter);
        } catch (BizException bizEx) {
            emitter.emit("error", Map.of("code", bizEx.getErrorCode().getCode(), "message", bizEx.getMessage()));
        } catch (Exception ex) {
            log.warn("[Baize KB Upload Classify SSE] stream failed: {}", ex.getMessage());
            emitter.emit("error", Map.of("code", "INTERNAL_ERROR", "message", ex.getMessage() != null ? ex.getMessage() : "智能分类流异常"));
        }
    }

    /** 用户确认 AI 分类结果后正式落库（支持导入已有库或新建推荐库） */
    @PostMapping("/upload-confirm")
    public ApiResponse<Map<String, Object>> uploadConfirm(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(knowledgeBaseService.confirmClassifiedUpload(payload, ctx));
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

    /** 智能体自主路由试算（确定性快速模式，保留兼容） */
    @PostMapping("/route-test")
    public ApiResponse<Map<String, Object>> routeTest(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        String query = payload != null && payload.get("query") != null ? String.valueOf(payload.get("query")) : "";
        return ApiResponse.ok(knowledgeBaseService.simulateRoute(query, ctx));
    }

    /** 智能体自主路由试算（大模型流式 SSE，实时推送思考过程 + KB-ACL 零信任边界核验） */
    @PostMapping(value = "/route-test-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void routeTestStream(@RequestBody Map<String, Object> payload, HttpServletResponse response) throws IOException {
        UserContext ctx = UserContextHolder.require();
        String query = payload != null && payload.get("query") != null ? String.valueOf(payload.get("query")) : "";
        String model = payload==null?"":ModelRegistry.selection(java.util.Objects.toString(payload.get("model"),""),
                java.util.Objects.toString(payload.get("reasoningEffort"),""));

        KnowledgeBaseService.StreamEventEmitter emitter = prepareSseResponse(response);
        try {
            knowledgeBaseService.simulateRouteStream(query, model, ctx, emitter);
        } catch (BizException bizEx) {
            emitter.emit("error", Map.of("code", bizEx.getErrorCode().getCode(), "message", bizEx.getMessage()));
        } catch (Exception ex) {
            log.warn("[Baize KB Route SSE] stream failed: {}", ex.getMessage());
            emitter.emit("error", Map.of("code", "INTERNAL_ERROR", "message", ex.getMessage() != null ? ex.getMessage() : "路由试算流异常"));
        }
    }

    private KnowledgeBaseService.StreamEventEmitter prepareSseResponse(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");

        PrintWriter writer = response.getWriter();
        return (eventType, data) -> {
            try {
                String json = objectMapper.writeValueAsString(data);
                writer.write("event: " + eventType + "\n");
                writer.write("data: " + json + "\n\n");
                writer.flush();
                response.flushBuffer();
            } catch (IOException ex) {
                log.debug("[Baize KB SSE] client disconnected during stream: {}", ex.getMessage());
            }
        };
    }
}
