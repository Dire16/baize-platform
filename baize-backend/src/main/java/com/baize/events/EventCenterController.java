package com.baize.events;

import com.baize.adapter.OntoObjectRecord;
import com.baize.agent.WorkspaceService;
import com.baize.common.ApiResponse;
import com.baize.ontology.OntologyKernelService;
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
    private final OntologyKernelService ontology;
    private final NamedParameterJdbcTemplate db;

    @GetMapping("/incidents")
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public ApiResponse<?> incidents() {
        var ctx = UserContextHolder.require();
        guard.assertMenuAccess(ctx,"events");
        var visible = ontology.queryInstances("Incident",Map.of(),ctx).stream()
                .filter(i -> WorkspaceService.canReadDomain(ctx,i.getIndustryDomain())).toList();
        if (visible.isEmpty()) return ApiResponse.ok(List.of());

        // Use the already projected records as the boundary for all supplementary data.
        var codes = visible.stream().map(OntoObjectRecord::getInstanceCode).toList();
        var metadata = db.queryForList("""
                SELECT i.instance_code AS code,i.created_at AS "createdAt",i.updated_at AS "updatedAt",
                       u.display_name AS owner, asset.title AS "backupName",
                       EXISTS(SELECT 1 FROM handover_todo t WHERE t.related_instance_code=i.instance_code
                              AND t.status='PENDING') AS handover,
                       (SELECT a.detail_message FROM audit_event_log a WHERE a.event_type='GROUP_SUPERVISE'
                          AND a.target_resource='ONTO_INST:'||i.instance_code ORDER BY a.id DESC LIMIT 1) AS supervision
                FROM onto_object_instance i LEFT JOIN sys_user_org u ON u.user_code=i.owner_id
                LEFT JOIN onto_object_instance asset ON asset.instance_code=i.properties->>'backupAssetCode'
                      AND asset.depot_id=i.depot_id AND asset.industry_domain=i.industry_domain AND asset.object_type_code='Asset'
                WHERE i.instance_code IN (:codes)
                """,Map.of("codes",codes));
        Map<String,Map<String,Object>> byCode = new HashMap<>();
        for (var row:metadata) byCode.put(row.get("code").toString(),row);

        var rules = db.queryForList("""
                SELECT industry_domain,rule_code,rule_name,bound_action_code,kb_id,original_text,rule_version,doc_ref_no FROM rule_definition
                WHERE status='ACTIVE' AND (target_object_type='Incident' OR target_object_type IS NULL)
                ORDER BY id
                """,Map.of());
        var rows = new ArrayList<Map<String,Object>>();
        for (var event:visible) {
            var row = new LinkedHashMap<>(byCode.getOrDefault(event.getInstanceCode(),Map.of()));
            row.put("event",event);
            if (!event.getProperties().containsKey("backupAssetCode")) row.remove("backupName");
            row.put("rules",rules.stream()
                    .filter(r -> "GENERAL".equals(r.get("industry_domain")) || event.getIndustryDomain().equals(r.get("industry_domain")))
                    .filter(r -> ctx.hasAllScope(ctx.getAllowedKbIds()) || ctx.getAllowedKbIds().contains(r.get("kb_id")))
                    .filter(r -> ctx.isSodReadonly() || event.getAuthorizedActions().contains(r.get("bound_action_code")))
                    .map(r -> Map.of("code",r.get("rule_code"),"name",r.get("rule_name"),
                            "description",r.get("original_text"),"version",r.get("rule_version"),
                            "source",Objects.toString(r.get("doc_ref_no"),""))).toList());
            rows.add(row);
        }
        return ApiResponse.ok(rows);
    }
}
