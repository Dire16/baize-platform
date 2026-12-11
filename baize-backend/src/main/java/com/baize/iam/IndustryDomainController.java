package com.baize.iam;

import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 行业域管理接口：
 * - GET /api/iam/domains/options：公共行业域字典（所有已登录用户可读，供元本体/沙盘/萃取工作台下拉）
 * - CRUD /api/iam/domains：需 iam（系统管理）菜单权限
 */
@RestController
@RequestMapping("/api/iam/domains")
@RequiredArgsConstructor
public class IndustryDomainController {

    private final IndustryDomainService industryDomainService;
    private final FourDimPermissionGuard permissionGuard;

    @GetMapping("/options")
    public ApiResponse<Map<String, Object>> options() {
        UserContextHolder.require();
        return ApiResponse.ok(industryDomainService.listDomainOptions());
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(industryDomainService.listAllDomains());
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(industryDomainService.createDomain(payload, ctx));
    }

    @PutMapping("/{domainCode}")
    public ApiResponse<Map<String, Object>> update(
            @PathVariable String domainCode,
            @RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(industryDomainService.updateDomain(domainCode, payload, ctx));
    }

    @DeleteMapping("/{domainCode}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable String domainCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        industryDomainService.deleteDomain(domainCode, ctx);
        return ApiResponse.ok(Map.of("deleted", true, "domainCode", domainCode));
    }
}
