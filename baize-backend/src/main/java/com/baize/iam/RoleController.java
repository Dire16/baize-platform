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
 * 角色管理接口：
 * - GET /api/iam/roles/options：公共角色字典（所有已登录用户可读，供本体编排台/预览器/工作台下拉）
 * - CRUD /api/iam/roles：需 iam 菜单治理权限
 */
@RestController
@RequestMapping("/api/iam/roles")
@RequiredArgsConstructor
public class RoleController {

    private final RoleService roleService;
    private final FourDimPermissionGuard permissionGuard;

    @GetMapping("/options")
    public ApiResponse<List<Map<String, Object>>> options() {
        UserContextHolder.require();
        return ApiResponse.ok(roleService.listRoleOptions());
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(roleService.listAllRoles());
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(roleService.createRole(payload, ctx));
    }

    @PutMapping("/{roleCode}")
    public ApiResponse<Map<String, Object>> update(
            @PathVariable String roleCode,
            @RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(roleService.updateRole(roleCode, payload, ctx));
    }

    @DeleteMapping("/{roleCode}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable String roleCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        roleService.deleteRole(roleCode, ctx);
        return ApiResponse.ok(Map.of("deleted", true, "roleCode", roleCode));
    }
}
