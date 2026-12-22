package com.baize.events;

import com.baize.adapter.OntoObjectRecord;
import com.baize.common.ApiResponse;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class EventCenterController {
    private final FourDimPermissionGuard guard;
    private final InboxService inbox;
    private final NamedParameterJdbcTemplate db;

    @GetMapping("/inbox")
    public ApiResponse<?> inbox() {
        var ctx = UserContextHolder.require();
        guard.assertMenuAccess(ctx,"events");
        return ApiResponse.ok(inbox.load(ctx,null).items());
    }

    @GetMapping("/incidents")
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public ApiResponse<?> incidents() {
        var ctx = UserContextHolder.require();
        guard.assertMenuAccess(ctx,"events");
        var incidents = inbox.incidents(ctx,null,false);
        if (incidents.isEmpty()) return ApiResponse.ok(List.of());
        var rules = db.queryForList("""
                SELECT industry_domain,rule_code,rule_name,bound_action_code,kb_id,original_text,rule_version,doc_ref_no FROM rule_definition
                WHERE status='ACTIVE' AND (target_object_type='Incident' OR target_object_type IS NULL)
                ORDER BY id
                """,Map.of());
        for (var row:incidents) {
            var event=(OntoObjectRecord)row.get("event");
            row.put("rules",rules.stream()
                    .filter(r -> "GENERAL".equals(r.get("industry_domain")) || event.getIndustryDomain().equals(r.get("industry_domain")))
                    .filter(r -> ctx.hasAllScope(ctx.getAllowedKbIds()) || ctx.getAllowedKbIds().contains(r.get("kb_id")))
                    .filter(r -> ctx.isSodReadonly() || event.getAuthorizedActions().contains(r.get("bound_action_code")))
                    .map(r -> Map.of("code",r.get("rule_code"),"name",r.get("rule_name"),
                            "description",r.get("original_text"),"version",r.get("rule_version"),
                            "source",Objects.toString(r.get("doc_ref_no"),""))).toList());
        }
        return ApiResponse.ok(incidents);
    }
}
