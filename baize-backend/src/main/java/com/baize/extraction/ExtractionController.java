package com.baize.extraction;

import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 萃取工作台全链路接口（仅数智配置管理员可见，后端强制校验菜单权）。
 */
@RestController
@RequestMapping("/api/extraction")
@RequiredArgsConstructor
public class ExtractionController {

    private final ExtractionService extractionService;
    private final FourDimPermissionGuard permissionGuard;

    @GetMapping("/presets")
    public ApiResponse<List<Map<String, Object>>> presets() {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "extraction");
        return ApiResponse.ok(extractionService.listPresets());
    }

    @PostMapping("/upload-excel")
    public ApiResponse<Map<String, Object>> uploadExcel(@RequestParam("file") MultipartFile file) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "extraction");
        return ApiResponse.ok(extractionService.inspectUploadedExcel(file, ctx));
    }

    @PostMapping("/extract")
    public ApiResponse<Map<String, Object>> extract(@RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "extraction");
        return ApiResponse.ok(extractionService.extractFourInOneDraft(body, ctx));
    }

    @GetMapping("/drafts")
    public ApiResponse<List<Map<String, Object>>> listDrafts() {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "extraction");
        return ApiResponse.ok(extractionService.listDrafts());
    }

    @PutMapping("/drafts/{draftCode}")
    public ApiResponse<Map<String, Object>> updateDraft(
            @PathVariable String draftCode,
            @RequestBody Map<String, Object> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "extraction");
        return ApiResponse.ok(extractionService.updateDraft(draftCode, body, ctx));
    }

    @PostMapping("/drafts/{draftCode}/impact-scan")
    public ApiResponse<Map<String, Object>> impactScan(
            @PathVariable String draftCode,
            @RequestBody(required = false) Map<String, String> body) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "extraction");
        String overrideSpel = body != null ? body.get("spelExpression") : null;
        return ApiResponse.ok(extractionService.runImpactScan(draftCode, overrideSpel, ctx));
    }

    @PostMapping("/drafts/{draftCode}/publish")
    public ApiResponse<Map<String, Object>> publishDraft(@PathVariable String draftCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "extraction");
        return ApiResponse.ok(extractionService.publishDraft(draftCode, ctx));
    }
}
