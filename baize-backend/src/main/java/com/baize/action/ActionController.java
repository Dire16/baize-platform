package com.baize.action;

import com.baize.adapter.HostedLedgerAdapter;
import com.baize.adapter.MockLegacyAdapter;
import com.baize.audit.AuditLogService;
import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Action 二次鉴权与 SoD 职责分离校验接口（第 1 周骨架，第 2 周接入动态表单完整事务写回）。
 */
@RestController
@RequestMapping("/api/actions")
@RequiredArgsConstructor
public class ActionController {

    private final FourDimPermissionGuard permissionGuard;
    private final AuditLogService auditLogService;
    private final HostedLedgerAdapter hostedLedgerAdapter;
    private final MockLegacyAdapter mockLegacyAdapter;

    @PostMapping("/verify-execute")
    public ApiResponse<Map<String, Object>> verifyAndExecute(@Valid @RequestBody ActionVerifyRequest request) {
        UserContext ctx = UserContextHolder.require();

        // 维度 4：Action 二次鉴权 + SoD 职责分离 + 场站归属 + 本人 OA 校验
        permissionGuard.assertActionAccess(ctx, request.getActionCode(), request.getTargetDepotId(), request.getApplicantCode());

        Map<String, Object> receipt = "ACTION_OA_LEAVE".equals(request.getActionCode())
                ? mockLegacyAdapter.executeWrite(request.getActionCode(), Map.of(), ctx)
                : hostedLedgerAdapter.executeWrite(request.getActionCode(), Map.of(), ctx);

        String traceId = auditLogService.recordAllowed(
                ctx,
                "ACTION_EXEC",
                "ACTION:" + request.getActionCode(),
                String.format("%s(%s) 通过四维二次鉴权执行 [%s]", ctx.getDisplayName(), ctx.getRoleName(), request.getActionCode()),
                List.of(),
                receipt
        );

        Map<String, Object> result = new LinkedHashMap<>(receipt);
        result.put("traceId", traceId);
        result.put("verifiedBy", "FourDimPermissionGuard");
        return ApiResponse.ok(result);
    }

    @Data
    public static class ActionVerifyRequest {
        @NotBlank(message = "actionCode 不能为空")
        private String actionCode;
        private String targetDepotId;
        private String applicantCode;
    }
}
