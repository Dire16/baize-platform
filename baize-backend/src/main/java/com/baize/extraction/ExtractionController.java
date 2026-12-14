package com.baize.extraction;

import com.baize.common.ApiResponse;
import com.baize.common.ErrorCode;
import com.baize.common.BizException;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 萃取工作台全链路接口（仅数智配置管理员可见，后端强制校验菜单权）。
 */
@Slf4j
@RestController
@RequestMapping("/api/extraction")
@RequiredArgsConstructor
public class ExtractionController {

    private final ExtractionService extractionService;
    private final FourDimPermissionGuard permissionGuard;
    private final ObjectMapper objectMapper;

    private void requireExtraction(UserContext ctx) {
        permissionGuard.assertMenuAccess(ctx, "extraction");
        if (ctx.isSodReadonly()) throw new BizException(ErrorCode.PERM_SOD_VIOLATION, "只读岗位不可管理萃取素材");
    }

    @GetMapping("/presets")
    public ApiResponse<List<Map<String, Object>>> presets() {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        return ApiResponse.ok(extractionService.listPresets());
    }

    /**
     * 统一多模态素材上传解析（支持录音、PDF/Word/文本、Excel/CSV）。
     */
    @PostMapping("/upload-material")
    public ApiResponse<Map<String, Object>> uploadMaterial(@RequestParam("file") MultipartFile file) {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        return ApiResponse.ok(extractionService.parseUploadedMaterial(file, ctx));
    }

    /**
     * 已上传音频/原始素材受权读取（供前端音频回放）。
     */
    @GetMapping("/materials/{materialId}")
    public ResponseEntity<byte[]> downloadMaterial(@PathVariable String materialId) {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        MaterialParserService.StoredMaterialFile stored = extractionService.loadStoredMaterial(materialId, ctx);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(stored.mimeType()))
                .cacheControl(CacheControl.noCache())
                .body(stored.bytes());
    }

    @PostMapping("/upload-excel")
    public ApiResponse<Map<String, Object>> uploadExcel(@RequestParam("file") MultipartFile file) {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        return ApiResponse.ok(extractionService.inspectUploadedExcel(file, ctx));
    }

    @PostMapping("/extract")
    public ApiResponse<Map<String, Object>> extract(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        return ApiResponse.ok(extractionService.extractFourInOneDraft(body, ctx));
    }

    /**
     * SSE 流式萃取接口：实时推送 stage / reasoning（大模型思考过程）/ content（JSON 生成流）/ done 事件。
     */
    @PostMapping(value = "/extract-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public void extractStream(@RequestBody Map<String, Object> body, HttpServletResponse response) throws IOException {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);

        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");

        PrintWriter writer = response.getWriter();
        ExtractionService.StreamEventEmitter emitter = (eventType, data) -> {
            try {
                String json = objectMapper.writeValueAsString(data);
                writer.write("event: " + eventType + "\n");
                writer.write("data: " + json + "\n\n");
                writer.flush();
                response.flushBuffer();
            } catch (IOException ex) {
                log.debug("[Baize Extraction SSE] client disconnected during stream: {}", ex.getMessage());
            }
        };

        try {
            extractionService.extractFourInOneDraftStream(body, ctx, emitter);
        } catch (BizException bizEx) {
            emitter.emit("error", Map.of("code", bizEx.getErrorCode().getCode(), "message", bizEx.getMessage()));
        } catch (Exception ex) {
            log.warn("[Baize Extraction SSE] stream failed: {}", ex.getMessage());
            emitter.emit("error", Map.of("code", "INTERNAL_ERROR", "message", ex.getMessage() != null ? ex.getMessage() : "流式萃取异常"));
        }
    }

    @GetMapping("/drafts")
    public ApiResponse<List<Map<String, Object>>> listDrafts(
            @RequestParam(value = "industryDomain", required = false) String industryDomain) {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        return ApiResponse.ok(extractionService.listDrafts(industryDomain, ctx));
    }

    @PutMapping("/drafts/{draftCode}")
    public ApiResponse<Map<String, Object>> updateDraft(
            @PathVariable String draftCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        return ApiResponse.ok(extractionService.updateDraft(draftCode, body, ctx));
    }

    @DeleteMapping("/drafts/{draftCode}")
    public ApiResponse<Map<String, Object>> deleteDraft(@PathVariable String draftCode) {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        return ApiResponse.ok(extractionService.deleteDraft(draftCode, ctx));
    }

    @PostMapping("/drafts/{draftCode}/impact-scan")
    public ApiResponse<Map<String, Object>> impactScan(
            @PathVariable String draftCode,
            @RequestBody(required = false) Map<String, String> body) {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        String overrideSpel = body != null ? body.get("spelExpression") : null;
        return ApiResponse.ok(extractionService.runImpactScan(draftCode, overrideSpel, ctx));
    }

    @PostMapping("/drafts/{draftCode}/publish")
    public ApiResponse<Map<String, Object>> publishDraft(
            @PathVariable String draftCode,
            @RequestBody(required = false) Map<String, Object> selection) {
        UserContext ctx = UserContextHolder.require();
        requireExtraction(ctx);
        permissionGuard.assertConfigWrite(ctx, "extraction");
        return ApiResponse.ok(extractionService.publishDraft(draftCode, selection, ctx));
    }
}
