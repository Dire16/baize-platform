package com.baize.action;

import com.baize.agent.WorkspaceService;
import com.baize.common.*;
import com.baize.security.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/actions")
@RequiredArgsConstructor
public class ActionController {
    private final FourDimPermissionGuard guard;
    private final WorkspaceService workspace;
    private final WorkspaceActionService execution;

    @PostMapping("/verify-execute")
    public ApiResponse<?> execute(@RequestBody WorkspaceActionService.Request req) {
        var ctx = UserContextHolder.require();
        guard.assertMenuAccess(ctx, "workspace");
        if (req.actionCode() == null || req.actionCode().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "缺少办理动作");
        }
        // Permission checks precede the transaction so denials remain in the audit log.
        guard.assertActionAccess(ctx,req.actionCode(),req.targetDepotId(),req.applicantCode());
        if (req.checkOnly()) return ApiResponse.ok(Map.of("verified",true));
        var scope = workspace.requireScope(ctx,req.scopeId());
        if ("ACTION_OA_LEAVE".equals(req.actionCode())) {
            guard.assertDatasourceAccess(ctx,"DS_MOCK_OA");
        }
        return ApiResponse.ok(execution.execute(ctx,scope,req));
    }
}
