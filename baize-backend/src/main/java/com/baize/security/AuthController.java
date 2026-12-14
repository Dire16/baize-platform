package com.baize.security;

import com.baize.audit.AuditLogService;
import com.baize.common.ApiResponse;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统一身份认证接口：
 * 1. 真实账号密码登录（BCrypt + 防爆破锁定 + JWT）；
 * 2. 退出登录与个人修改密码；
 * 3. 保留演示模式一键切换预设角色（受 baize.security.demo-quick-switch-enabled 开关控制）。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuthController {

    private final UserOrgRepository userOrgRepository;
    private final JwtTokenService jwtTokenService;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    @Value("${baize.security.demo-quick-switch-enabled:false}")
    private boolean demoQuickSwitchEnabled;

    @Value("${baize.security.max-login-failures:5}")
    private int maxLoginFailures;

    @Value("${baize.security.lock-minutes:15}")
    private int lockMinutes;

    @GetMapping("/health")
    public ApiResponse<Map<String, Object>> health() {
        return ApiResponse.ok(Map.of(
                "service", "baize-platform",
                "slogan", "晓万物之情，定万象之规",
                "status", "UP"
        ));
    }

    @GetMapping("/auth/config")
    public ApiResponse<Map<String, Object>> authConfig() {
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("demoQuickSwitchEnabled", demoQuickSwitchEnabled);
        cfg.put("maxLoginFailures", maxLoginFailures);
        cfg.put("lockMinutes", lockMinutes);
        return ApiResponse.ok(cfg);
    }

    @GetMapping("/auth/preset-roles")
    public ApiResponse<List<UserContext>> listPresetRoles() {
        if (!demoQuickSwitchEnabled) {
            return ApiResponse.ok(Collections.emptyList());
        }
        return ApiResponse.ok(userOrgRepository.findDemoPresetUsers());
    }

    @PostMapping("/auth/login")
    public ApiResponse<Map<String, Object>> login(@Valid @RequestBody LoginRequest request) {
        UserOrgRepository.AuthCredentialRecord cred = userOrgRepository.findAuthRecordByLoginId(request.getUsername())
                .orElseThrow(() -> {
                    auditLogService.loginDenied(null, "INVALID_CREDENTIALS");
                    return new BizException(ErrorCode.INVALID_CREDENTIALS, "账号或密码错误");
                });

        if (!"ACTIVE".equalsIgnoreCase(cred.getStatus())) {
            auditLogService.loginDenied(userOrgRepository.findAnyByUserCode(cred.getUserCode()).orElse(null),"ACCOUNT_DISABLED");
            throw new BizException(ErrorCode.ACCOUNT_DISABLED, "账号 [" + cred.getUsername() + "] 已被禁用，请联系管理员");
        }

        Instant now = Instant.now();
        if (cred.getLockedUntil() != null && cred.getLockedUntil().isAfter(now)) {
            auditLogService.loginDenied(userOrgRepository.findByUserCode(cred.getUserCode()).orElse(null),"ACCOUNT_LOCKED");
            long remainMin = Math.max(1, Duration.between(now, cred.getLockedUntil()).toMinutes() + 1);
            throw new BizException(ErrorCode.ACCOUNT_LOCKED, "账号已临时锁定，请 " + remainMin + " 分钟后重试或联系管理员重置密码");
        }

        if (cred.getPasswordHash() == null || !passwordEncoder.matches(request.getPassword(), cred.getPasswordHash())) {
            int nextFail = cred.getLoginFailCount() + 1;
            Instant lockUntil = nextFail >= maxLoginFailures ? now.plus(Duration.ofMinutes(lockMinutes)) : null;
            userOrgRepository.recordLoginFailure(cred.getUserCode(), nextFail, lockUntil);
            auditLogService.loginDenied(userOrgRepository.findByUserCode(cred.getUserCode()).orElse(null),
                    lockUntil != null ? "ACCOUNT_LOCKED" : "INVALID_CREDENTIALS");
            if (lockUntil != null) {
                throw new BizException(ErrorCode.ACCOUNT_LOCKED,
                        String.format("密码连续输错 %d 次，账号已锁定 %d 分钟", nextFail, lockMinutes));
            }
            int remain = Math.max(1, maxLoginFailures - nextFail);
            throw new BizException(ErrorCode.INVALID_CREDENTIALS,
                    String.format("账号或密码错误（还可尝试 %d 次）", remain));
        }

        userOrgRepository.recordLoginSuccess(cred.getUserCode());
        UserContext ctx = userOrgRepository.findByUserCode(cred.getUserCode())
                .orElseThrow(() -> new BizException(ErrorCode.USER_NOT_FOUND, "账号状态异常，无法加载权限上下文"));

        String token = jwtTokenService.generateToken(ctx);
        auditLogService.recordAllowed(
                ctx,
                "AUTH_LOGIN",
                "AUTH:" + ctx.getUserCode(),
                String.format("%s（%s）通过账号密码登录系统", ctx.getDisplayName(), ctx.getUsername()),
                List.of(),
                Map.of("loginMethod", "PASSWORD", "roleCodes", ctx.getRoleCodes(), "deptCode", ctx.getDeptCode())
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", token);
        result.put("user", ctx);
        return ApiResponse.ok(result);
    }

    @PostMapping("/auth/switch-role")
    public ApiResponse<Map<String, Object>> switchRole(@Valid @RequestBody SwitchRoleRequest request) {
        if (!demoQuickSwitchEnabled) {
            throw new BizException(ErrorCode.DEMO_SWITCH_DISABLED, "当前环境已关闭演示模式免密切换，请使用账号密码登录");
        }
        UserContext ctx = userOrgRepository.findByUserCode(request.getUserCode())
                .orElseThrow(() -> new BizException(ErrorCode.USER_NOT_FOUND, "未找到可用的角色账号: " + request.getUserCode()));
        if (!ctx.isDemoPreset()) {
            throw new BizException(ErrorCode.DEMO_SWITCH_DISABLED, "账号 [" + ctx.getUsername() + "] 非演示预设账号，请使用账号密码登录");
        }

        String token = jwtTokenService.generateToken(ctx);
        auditLogService.recordAllowed(
                ctx,
                "AUTH_LOGIN",
                "AUTH:" + ctx.getUserCode(),
                String.format("演示模式一键切换身份为 %s（%s）", ctx.getDisplayName(), ctx.getRoleName()),
                List.of(),
                Map.of("loginMethod", "DEMO_QUICK_SWITCH", "roleCodes", ctx.getRoleCodes())
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", token);
        result.put("user", ctx);
        return ApiResponse.ok(result);
    }

    @PostMapping("/auth/logout")
    public ApiResponse<Map<String, Object>> logout() {
        UserContext ctx = UserContextHolder.get();
        if (ctx != null) {
            auditLogService.recordAllowed(
                    ctx,
                    "AUTH_LOGOUT",
                    "AUTH:" + ctx.getUserCode(),
                    String.format("%s（%s）主动退出登录", ctx.getDisplayName(), ctx.getUsername()),
                    List.of(),
                    Map.of("userCode", ctx.getUserCode())
            );
        }
        return ApiResponse.ok(Map.of("loggedOut", true));
    }

    @PostMapping("/auth/change-password")
    public ApiResponse<Map<String, Object>> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        UserContext ctx = UserContextHolder.require();
        UserOrgRepository.AuthCredentialRecord cred = userOrgRepository.findAuthRecordByLoginId(ctx.getUserCode())
                .orElseThrow(() -> new BizException(ErrorCode.USER_NOT_FOUND, "未找到当前登录账号"));

        if (!passwordEncoder.matches(request.getOldPassword(), cred.getPasswordHash())) {
            throw new BizException(ErrorCode.INVALID_CREDENTIALS, "当前原密码不正确");
        }
        if (request.getOldPassword().equals(request.getNewPassword())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "新密码不能与原密码相同");
        }

        String encoded = passwordEncoder.encode(request.getNewPassword());
        userOrgRepository.updatePasswordHash(ctx.getUserCode(), encoded, false);
        auditLogService.recordAllowed(
                ctx,
                "IAM_USER_CHANGE",
                "USER:" + ctx.getUserCode(),
                String.format("%s 修改了个人登录密码", ctx.getDisplayName()),
                List.of(),
                Map.of("action", "CHANGE_PASSWORD")
        );
        return ApiResponse.ok(Map.of("changed", true));
    }

    @GetMapping("/auth/me")
    public ApiResponse<UserContext> currentUser() {
        return ApiResponse.ok(UserContextHolder.require());
    }

    @Data
    public static class LoginRequest {
        @NotBlank(message = "登录账号不能为空")
        private String username;
        @NotBlank(message = "登录密码不能为空")
        private String password;
    }

    @Data
    public static class SwitchRoleRequest {
        @NotBlank(message = "userCode 不能为空")
        private String userCode;
    }

    @Data
    public static class ChangePasswordRequest {
        @NotBlank(message = "原密码不能为空")
        private String oldPassword;
        @NotBlank(message = "新密码不能为空")
        @Size(min = 6, max = 64, message = "新密码长度须为 6-64 位")
        private String newPassword;
    }
}
