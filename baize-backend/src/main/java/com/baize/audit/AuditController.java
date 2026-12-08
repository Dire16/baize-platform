package com.baize.audit;

import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 全链路审计账本查询接口（供集团监管与数智配置管理员复盘越权拦截与操作留痕）。
 */
@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditLogService auditLogService;
    private final FourDimPermissionGuard permissionGuard;

    @GetMapping("/logs")
    public ApiResponse<List<Map<String, Object>>> listLogs(@RequestParam(defaultValue = "30") int limit) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "audit");
        return ApiResponse.ok(auditLogService.listRecentLogs(limit));
    }
}
