package com.baize.audit;

import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 全链路审计账本查询接口（供集团监管与数智配置管理员复盘越权拦截与操作留痕）。
 */
@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
public class AuditController {

    private final FourDimPermissionGuard permissionGuard;

    private final AuditReviewService review;

    private UserContext viewer() {
        var ctx=UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx,"audit");
        permissionGuard.assertActionAccess(ctx,"ACTION_AUDIT_REPLAY",null,null);
        return ctx;
    }

    @GetMapping("/cases")
    public ApiResponse<?> cases(@RequestParam(defaultValue="") String q, @RequestParam(defaultValue="") String depot,
                                @RequestParam(defaultValue="") String status, @RequestParam(defaultValue="1") int page) {
        return ApiResponse.ok(review.cases(viewer(),q,depot,status,page));
    }

    @GetMapping("/replay")
    public ApiResponse<?> replay(@RequestParam String instanceCode) {
        return ApiResponse.ok(review.replay(viewer(),instanceCode));
    }

    @PostMapping("/supervise")
    public ApiResponse<?> supervise(@RequestBody Map<String,String> body) {
        var ctx=viewer();
        permissionGuard.assertActionAccess(ctx,"ACTION_GROUP_SUPERVISE",null,null);
        return ApiResponse.ok(review.supervise(ctx,body.get("instanceCode"),body.get("note")));
    }

    @GetMapping("/ledger")
    public ApiResponse<?> ledger(@RequestParam Map<String,String> params, @RequestParam(defaultValue="1") int page) {
        return ApiResponse.ok(review.ledger(viewer(),params,page));
    }

    @GetMapping("/performance")
    public ApiResponse<?> performance(@RequestParam(defaultValue="30") int days, @RequestParam(defaultValue="") String depot) {
        return ApiResponse.ok(review.performance(viewer(),days,depot));
    }

    @GetMapping("/logs")
    public ApiResponse<List<Map<String, Object>>> listLogs(@RequestParam(defaultValue = "30") int limit) {
        return ApiResponse.ok(review.recent(viewer(),limit));
    }
}
