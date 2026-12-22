package com.baize.events;

import com.baize.adapter.OntoObjectRecord;
import com.baize.agent.WorkspaceService;
import com.baize.agent.WorkspaceService.Scope;
import com.baize.ontology.OntologyKernelService;
import com.baize.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** A read-only view over the existing event and collaboration records. */
@Service
@RequiredArgsConstructor
public class InboxService {
    private final OntologyKernelService ontology;
    private final NamedParameterJdbcTemplate db;

    public record Item(String id, String kind, String title, String status, String site, String scopeId,
                       boolean handover, String priority, boolean supervised) {}

    public record Snapshot(List<Item> items, Integer attentionCount) {}

    private static final Set<String> OPEN_STATES=Set.of("OPEN","DISPATCHING","IN_PROGRESS");

    // A reminder on a work order is a property of that item, never another work order.
    private String kind(UserContext ctx, OntoObjectRecord event, boolean mine) {
        if (!ctx.getAllowedMenus().contains("workspace") || ctx.isSodReadonly()) return "";
        var actions=event.getAuthorizedActions();
        if ("OPEN".equals(event.getStatus()) && "TRANSIT".equals(event.getIndustryDomain())
                && actions.contains("ACTION_DISPATCH_WORKORDER")) return "dispatch";
        if (Set.of("DISPATCHING","IN_PROGRESS").contains(event.getStatus())
                && ctx.getUserCode().equals(event.getOwnerId())
                && actions.contains("ACTION_REPAIR_FEEDBACK")) return "repair";
        return mine && OPEN_STATES.contains(event.getStatus()) ? "handover" : "";
    }

    List<Map<String,Object>> incidents(UserContext ctx,Scope scope,boolean openOnly) {
        Map<String,Object> filters = scope==null ? Map.of() :
                Map.of("depotId",scope.depotId(),"industryDomain",scope.industryDomain());
        if(openOnly) {
            filters=new HashMap<>(filters);
            filters.put("openIncidentsOnly",true);
        }
        var visible = ontology.queryInstances("Incident",filters,ctx).stream()
                .filter(i -> WorkspaceService.canReadDomain(ctx,i.getIndustryDomain()))
                .filter(i -> !openOnly || OPEN_STATES.contains(i.getStatus())).toList();
        if (visible.isEmpty()) return List.of();

        // Use the already projected records as the boundary for all supplementary data.
        var codes = visible.stream().map(OntoObjectRecord::getInstanceCode).toList();
        var metadata = db.queryForList("""
                SELECT i.instance_code AS code,i.created_at AS "createdAt",i.updated_at AS "updatedAt",
                       i.properties->>'priority' AS priority,
                       EXISTS(SELECT 1 FROM handover_todo t WHERE t.related_instance_code=i.instance_code
                              AND t.status='PENDING' AND t.assignee_code=:me) AS "myHandover",
                       u.display_name AS owner, asset.title AS "backupName",
                       EXISTS(SELECT 1 FROM handover_todo t WHERE t.related_instance_code=i.instance_code
                              AND t.status='PENDING') AS handover,
                       (SELECT a.detail_message FROM audit_event_log a WHERE a.event_type='GROUP_SUPERVISE'
                          AND a.target_resource='ONTO_INST:'||i.instance_code ORDER BY a.id DESC LIMIT 1) AS supervision
                FROM onto_object_instance i LEFT JOIN sys_user_org u ON u.user_code=i.owner_id
                LEFT JOIN onto_object_instance asset ON asset.instance_code=i.properties->>'backupAssetCode'
                      AND asset.depot_id=i.depot_id AND asset.industry_domain=i.industry_domain AND asset.object_type_code='Asset'
                WHERE i.instance_code IN (:codes)
                """,Map.of("codes",codes,"me",ctx.getUserCode()));
        Map<String,Map<String,Object>> byCode = new HashMap<>();
        for (var row:metadata) byCode.put(row.get("code").toString(),row);

        var rows = new ArrayList<Map<String,Object>>();
        for (var event:visible) {
            var row=byCode.get(event.getInstanceCode());
            if (row==null) continue;
            row.put("event",event);
            row.put("pendingKind",kind(ctx,event,Boolean.TRUE.equals(row.get("myHandover"))));
            if (!event.getProperties().containsKey("backupAssetCode")) row.remove("backupName");
            rows.add(row);
        }
        return rows;
    }

    List<Map<String,Object>> messages(UserContext ctx,boolean pendingOnly) {
        // Keep the same recipient and completion test in the center and in the inbox.
        return db.queryForList("""
                SELECT t.task_code AS code, t.sender_code AS "senderCode", s.display_name AS sender,
                       r.display_name AS recipient, t.content, t.result, t.created_at AS "createdAt",
                       t.form_batch IS NOT NULL AS "formTask",
                       t.started_at AS "startedAt", t.completed_at AS "completedAt",
                       CASE WHEN t.recipient_code<>:me OR t.completed_at IS NOT NULL THEN ''
                            WHEN t.form_batch IS NOT NULL THEN 'form' ELSE 'message' END AS "pendingKind"
                FROM collaboration_task t
                JOIN sys_user_org s ON s.user_code=t.sender_code
                JOIN sys_user_org r ON r.user_code=t.recipient_code
                WHERE (t.recipient_code=:me OR t.sender_code=:me)
                  AND (NOT :pendingOnly OR (t.recipient_code=:me AND t.completed_at IS NULL))
                ORDER BY t.created_at DESC
                """,Map.of("me",ctx.getUserCode(),"pendingOnly",pendingOnly));
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Snapshot load(UserContext ctx,Scope scope) {
        boolean center=ctx.getAllowedMenus().contains("events");
        if (!center) Objects.requireNonNull(scope,"Workspace-only access requires a validated scope");
        var items=new ArrayList<Item>();
        var active=incidents(ctx,scope,true);
        Integer attentionCount=center && ctx.isSodReadonly() ? active.size() : null;
        for (var row:active) {
            var kind=(String)row.get("pendingKind");
            if (kind.isEmpty()) continue;
            var event=(OntoObjectRecord)row.get("event");
            items.add(new Item(event.getInstanceCode(),kind,event.getTitle(),event.getStatus(),
                    event.getDepotName(),event.getDepotId()+"/"+event.getIndustryDomain(),
                    Boolean.TRUE.equals(row.get("myHandover")),Objects.toString(row.get("priority"),""),
                    row.get("supervision")!=null));
        }
        if (center) for (var row:messages(ctx,true)) {
            String text=(String)row.get("content");
            String title=text.codePointCount(0,text.length())>100 ? text.substring(0,text.offsetByCodePoints(0,100))+"…" : text;
            items.add(new Item((String)row.get("code"),(String)row.get("pendingKind"),title,
                    row.get("startedAt")==null?"PENDING":"IN_PROGRESS",(String)row.get("sender"),"",
                    false,"",false));
        }
        items.sort(Comparator.comparing(item -> !"URGENT".equals(item.priority())));
        return new Snapshot(items,attentionCount);
    }
}
