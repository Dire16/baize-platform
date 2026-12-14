package com.baize.rule;

import com.baize.common.ApiResponse;
import com.baize.security.UserContext;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 强制规章 ⚖️ RULES 管理、SpEL 安全沙箱试算与智能编译接口。
 */
@RestController
@RequestMapping("/api/rules")
@RequiredArgsConstructor
public class RuleController {

    private final RuleService ruleService;

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> listRules(
            @RequestParam(required = false) String kbId,
            @RequestParam(required = false) String industryDomain,
            @RequestParam(required = false) String enforcementLevel,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean includeInactive
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(ruleService.listRules(ctx, kbId, industryDomain, enforcementLevel, keyword, includeInactive));
    }

    @GetMapping("/{ruleCode}")
    public ApiResponse<Map<String, Object>> getRule(@PathVariable String ruleCode) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(ruleService.findRuleByCode(ruleCode, ctx));
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> createRule(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(ruleService.createRule(payload, ctx));
    }

    @PutMapping("/{ruleCode}")
    public ApiResponse<Map<String, Object>> updateRule(
            @PathVariable String ruleCode,
            @RequestBody Map<String, Object> payload
    ) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(ruleService.updateRule(ruleCode, payload, ctx));
    }

    @PatchMapping("/{ruleCode}/status")
    public ApiResponse<Map<String, Object>> toggleStatus(
            @PathVariable String ruleCode,
            @RequestBody(required = false) Map<String, Object> payload
    ) {
        UserContext ctx = UserContextHolder.require();
        String target = payload != null && payload.get("status") != null ? String.valueOf(payload.get("status")) : null;
        return ApiResponse.ok(ruleService.toggleStatus(ruleCode, target, ctx));
    }

    @PostMapping("/{ruleCode}/restore/{version}")
    public ApiResponse<?> restore(@PathVariable String ruleCode,@PathVariable int version) {
        return ApiResponse.ok(ruleService.restorePrevious(ruleCode,version,UserContextHolder.require()));
    }

    @DeleteMapping("/{ruleCode}")
    public ApiResponse<Map<String, Object>> deleteRule(@PathVariable String ruleCode) {
        UserContext ctx = UserContextHolder.require();
        ruleService.deleteRule(ruleCode, ctx);
        return ApiResponse.ok(Map.of("deleted", true, "ruleCode", ruleCode));
    }

    /** SpEL 语法预检与沙箱试算（自动注入当前用户 #user IAM 上下文） */
    @PostMapping("/validate-spel")
    public ApiResponse<Map<String, Object>> validateSpel(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(ruleService.validateAndTestSpel(payload, ctx));
    }

    /** 新规发布前影响面实时测算（扫描全平台在途未闭环异常事件） */
    @PostMapping("/impact-scan")
    public ApiResponse<Map<String, Object>> impactScan(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(ruleService.scanImpact(payload, ctx));
    }

    /** 红头文件条款一键编译为 SpEL 规章草稿 */
    @PostMapping("/compile-from-text")
    public ApiResponse<Map<String, Object>> compileFromText(@RequestBody Map<String, Object> payload) {
        UserContext ctx = UserContextHolder.require();
        return ApiResponse.ok(ruleService.compileFromText(payload, ctx));
    }
}
