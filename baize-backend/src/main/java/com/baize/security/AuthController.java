package com.baize.security;

import com.baize.common.ApiResponse;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 身份认证与 4 预设角色一键切换接口。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuthController {

    private final UserOrgRepository userOrgRepository;
    private final JwtTokenService jwtTokenService;

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        return ApiResponse.ok(Map.of(
                "service", "baize-platform",
                "slogan", "晓万物之情，定万象之规",
                "status", "UP"
        ));
    }

    @GetMapping("/auth/preset-roles")
    public ApiResponse<List<UserContext>> listPresetRoles() {
        return ApiResponse.ok(userOrgRepository.findAllActiveUsers());
    }

    @PostMapping("/auth/switch-role")
    public ApiResponse<Map<String, Object>> switchRole(@Valid @RequestBody SwitchRoleRequest request) {
        UserContext ctx = userOrgRepository.findByUserCode(request.getUserCode())
                .orElseThrow(() -> new BizException(ErrorCode.USER_NOT_FOUND, "未找到角色账号: " + request.getUserCode()));
        String token = jwtTokenService.generateToken(ctx);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", token);
        result.put("user", ctx);
        return ApiResponse.ok(result);
    }

    @GetMapping("/auth/me")
    public ApiResponse<UserContext> currentUser() {
        return ApiResponse.ok(UserContextHolder.require());
    }

    @Data
    public static class SwitchRoleRequest {
        @NotBlank(message = "userCode 不能为空")
        private String userCode;
    }
}
