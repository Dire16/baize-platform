package com.baize.iam;

import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 部门与组织架构管理接口：
 * - GET /api/iam/departments/options：公共字典（所有已登录用户可读，供顶部栏及各业务模块使用）
 * - CRUD /api/iam/departments：需 iam 菜单治理权限
 */
@RestController
@RequestMapping("/api/iam/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService departmentService;
    private final FourDimPermissionGuard permissionGuard;

    @GetMapping("/options")
    public ApiResponse<Map<String, Object>> options() {
        UserContextHolder.require();
        return ApiResponse.ok(departmentService.listDepartmentsWithTree(true));
    }

    @GetMapping
    public ApiResponse<Map<String, Object>> list() {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(departmentService.listDepartmentsWithTree(false));
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(departmentService.createDepartment(payload, ctx));
    }

    @PutMapping("/{deptCode}")
    public ApiResponse<Map<String, Object>> update(
            @PathVariable String deptCode,
            @RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        return ApiResponse.ok(departmentService.updateDepartment(deptCode, payload, ctx));
    }

    @DeleteMapping("/{deptCode}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable String deptCode) {
        UserContext ctx = UserContextHolder.require();
        permissionGuard.assertMenuAccess(ctx, "iam");
        departmentService.deleteDepartment(deptCode, ctx);
        return ApiResponse.ok(Map.of("deleted", true, "deptCode", deptCode));
    }
}
