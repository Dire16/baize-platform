package com.baize.rule;

import com.baize.common.ApiResponse;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 强制规章 ⚖️ RULES 查询接口（第 2 周将接入 SpEL SimpleEvaluationContext 沙箱执行器）。
 */
@RestController
@RequestMapping("/api/rules")
@RequiredArgsConstructor
public class RuleController {

    private final JdbcTemplate jdbcTemplate;

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> listRules() {
        UserContextHolder.require();
        List<Map<String, Object>> rules = jdbcTemplate.query(
                """
                SELECT rule_code, rule_name, kb_id, doc_ref_no, original_text,
                       spel_expression, enforcement_level, bound_action_code, violation_message, status
                FROM rule_definition
                WHERE status = 'ACTIVE'
                ORDER BY id ASC
                """,
                (rs, rowNum) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("ruleCode", rs.getString("rule_code"));
                    row.put("ruleName", rs.getString("rule_name"));
                    row.put("kbId", rs.getString("kb_id"));
                    row.put("docRefNo", rs.getString("doc_ref_no"));
                    row.put("originalText", rs.getString("original_text"));
                    row.put("spelExpression", rs.getString("spel_expression"));
                    row.put("enforcementLevel", rs.getString("enforcement_level"));
                    row.put("boundActionCode", rs.getString("bound_action_code"));
                    row.put("violationMessage", rs.getString("violation_message"));
                    return row;
                }
        );
        return ApiResponse.ok(rules);
    }
}
