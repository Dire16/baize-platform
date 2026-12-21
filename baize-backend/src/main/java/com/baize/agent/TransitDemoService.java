package com.baize.agent;

import com.baize.adapter.OntoObjectRecord;
import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.ontology.OntologyKernelService;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Reset only local incidents created by the West depot demonstration. */
@Service
@RequiredArgsConstructor
public class TransitDemoService {
    private final WorkspaceService workspace;
    private final OntologyKernelService ontology;
    private final FourDimPermissionGuard guard;
    private final AuditLogService audit;
    private final JdbcTemplate jdbc;

    @Value("${baize.security.demo-quick-switch-enabled:false}")
    private boolean demoEnabled;

    @Transactional
    public OntoObjectRecord start(UserContext ctx, boolean resetPrevious) {
        if (!demoEnabled || !ctx.isDemoPreset() || !"EMP_ZHANG".equals(ctx.getUserCode())) {
            throw new BizException(ErrorCode.DEMO_SWITCH_DISABLED, "当前身份不能创建或重置演示事件");
        }
        var scope = workspace.requireScope(ctx, "DEPOT_WEST/TRANSIT");
        guard.assertActionAccess(ctx, "ACTION_DISPATCH_WORKORDER", scope.depotId(), null);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtext('baize:demo:DEPOT_WEST:TRANSIT'))", rs -> {});
        var source = workspace.incident(ctx, scope, "INC-WEST-2026-001");
        if (resetPrevious) archivePrevious(ctx, scope);
        var props = new HashMap<>(source.getProperties());
        props.keySet().retainAll(Set.of("assetCode","lineOrZone","faultCode","faultSummary","affectedPassengers","estimatedCost"));
        props.put("demo", true);
        return ontology.createInstance(Map.of("title","演示 · " + source.getTitle(), "depotId",scope.depotId(),
                "industryDomain",scope.industryDomain(), "severity",source.getSeverity(),"properties",props),ctx);
    }

    private void archivePrevious(UserContext ctx, WorkspaceService.Scope scope) {
        // As in regular dispatch/repair, lock incidents before vehicles. A reset is never a repair.
        var previous = jdbc.queryForList("""
            SELECT instance_code, status, properties->>'backupAssetCode' AS vehicle
            FROM onto_object_instance
            WHERE object_type_code='Incident' AND source_mode='HOSTED_LEDGER'
              AND depot_id=? AND industry_domain=? AND properties @> '{"demo":true}'::jsonb
              AND status IN ('OPEN','DISPATCHING','IN_PROGRESS')
            ORDER BY id FOR UPDATE
            """, scope.depotId(), scope.industryDomain());
        for (var row : previous) {
            String code = (String) row.get("instance_code");
            String vehicle = (String) row.get("vehicle");
            jdbc.update("UPDATE onto_object_instance SET status='DEMO_RESET', updated_at=now() WHERE instance_code=?", code);
            int cancelled = jdbc.update("""
                UPDATE handover_todo SET status='CANCELLED', resolved_at=now()
                WHERE related_instance_code=? AND depot_id=? AND status='PENDING'
                  AND missing_field_name='estimatedRecoveryTime'
                """, code, scope.depotId());
            boolean released = vehicle != null && !"OPEN".equals(row.get("status")) && jdbc.update("""
                UPDATE onto_object_instance a SET status='STANDBY', updated_at=now()
                WHERE a.instance_code=? AND a.depot_id=? AND a.industry_domain=?
                  AND a.object_type_code='Asset' AND a.source_mode='HOSTED_LEDGER' AND a.status='RESERVED'
                  AND NOT EXISTS (
                    SELECT 1 FROM onto_object_instance other
                    WHERE other.properties->>'backupAssetCode'=a.instance_code
                      AND other.status NOT IN ('CLOSED','DEMO_RESET','CANCELLED')
                  )
                """, vehicle, scope.depotId(), scope.industryDomain()) == 1;
            audit.recordAllowed(ctx, "DEMO_RESET", "ONTO_INST:" + code,
                    "归档公交演示事件 " + code + (released ? "，释放备用车 " + vehicle : ""),
                    List.of(), Map.of("instanceCode",code,"fromStatus",row.get("status"),"status","DEMO_RESET",
                            "cancelledTodos",cancelled,"releasedAsset",released ? vehicle : ""));
        }
    }
}
