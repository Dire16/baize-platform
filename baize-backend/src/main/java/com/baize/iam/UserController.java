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
 * 用户管理接口：
 * - GET /api/iam/users/options：在职用户轻量目录（登录后可读，供工单派单/交接人选择）
 * - CRUD / 启停 / 重置密码 / 有效权限快照：需 iam 菜单治理权限
 */
@RestController
@RequestMapping("/api/iam/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final FourDimPermissionGuard permissionGuard;

    @GetMapping("/options")
    public ApiResponse<List<Map<String, Object>>> options(
            @RequestParam(required = false) String deptCode,
            @RequestParam(required = false) String roleCode) {
        UserContextHolder.require();
        return ApiResponse.ok(userService.listUserOptions(deptCode, roleCode));
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String deptCode,
            @RequestParam(required = false) String roleCode,
            @RequestParam(required = false) String status) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(userService.listUsers(keyword, deptCode, roleCode, status));
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(userService.createUser(payload, ctx));
    }

    @PutMapping("/{userCode}")
    public ApiResponse<Map<String, Object>> update(
            @PathVariable String userCode,
            @RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(userService.updateUser(userCode, payload, ctx));
    }

    @PutMapping("/{userCode}/status")
    public ApiResponse<Map<String, Object>> updateStatus(
            @PathVariable String userCode,
            @RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        String status = payload.get("status") != null ? String.valueOf(payload.get("status")) : "ACTIVE";
        return ApiResponse.ok(userService.updateUserStatus(userCode, status, ctx));
    }

    @PostMapping("/{userCode}/reset-password")
    public ApiResponse<Map<String, Object>> resetPassword(
            @PathVariable String userCode,
            @RequestBody(required = false) Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        String newPassword = payload != null && payload.get("newPassword") != null
                ? String.valueOf(payload.get("newPassword"))
                : null;
        return ApiResponse.ok(userService.resetPassword(userCode, newPassword, ctx));
    }

    @DeleteMapping("/{userCode}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable String userCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        userService.deleteUser(userCode, ctx);
        return ApiResponse.ok(Map.of("deleted", true, "userCode", userCode));
    }

    @GetMapping("/{userCode}/effective-permissions")
    public ApiResponse<UserContext> effectivePermissions(@PathVariable String userCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(userService.getEffectivePermissions(userCode));
    }
}
