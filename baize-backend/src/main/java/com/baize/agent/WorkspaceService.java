package com.baize.agent;

import com.baize.adapter.HostedLedgerAdapter;
import com.baize.adapter.OntoObjectRecord;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.iam.UserService;
import com.baize.ontology.OntologyKernelService;
import com.baize.rule.SpelRuleEngine;
import com.baize.rule.ActionRules;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class WorkspaceService {
    private final JdbcTemplate jdbc;
    private final FourDimPermissionGuard guard;
    private final HostedLedgerAdapter ledger;
    private final OntologyKernelService ontology;
    private final UserService users;
    private final SpelRuleEngine spel;
    private final ActionRules actionRules;

    public record Scope(String id, String name, String depotId, String industryDomain) {}

    public static boolean canReadDomain(UserContext ctx, String domain) {
        return ctx.hasAllScope(ctx.getAllowedDatasources()) || ctx.getAllowedDatasources().contains(switch (domain) {
            case "TRANSIT" -> "DS_HOSTED_BUS";
            case "WATER" -> "DS_WATER_SCADA";
            default -> "DS_" + domain;
        });
    }

    public List<Scope> scopes(UserContext ctx) {
        guard.assertMenuAccess(ctx, "workspace");
        // Do not require an incident to exist before a site can use its other business objects.
        var available = jdbc.query("""
                SELECT DISTINCT i.depot_id, d.dept_name, i.industry_domain, b.domain_name
                FROM onto_object_instance i
                JOIN sys_department d ON d.dept_code=i.depot_id AND d.status='ACTIVE'
                JOIN sys_industry_domain b ON b.domain_code=i.industry_domain AND b.status='ACTIVE'
                WHERE i.industry_domain<>'GENERAL'
                ORDER BY i.depot_id, i.industry_domain
                """, (rs,n) -> new Scope(rs.getString(1) + "/" + rs.getString(3),
                rs.getString(2) + " · " + rs.getString(4),rs.getString(1),rs.getString(3)))
                .stream().filter(s -> ctx.hasAllScope(ctx.getAllowedDepotIds()) || ctx.getAllowedDepotIds().contains(s.depotId()))
                .filter(s -> canReadDomain(ctx,s.industryDomain())).toList();
        // A personal business form may be the very first record in this department.
        if (available.stream().anyMatch(s -> s.depotId().equals(ctx.getDepotId())) || ctx.getDepotId()==null
                || !ctx.hasAllScope(ctx.getAllowedDepotIds()) && !ctx.getAllowedDepotIds().contains(ctx.getDepotId())) return available;
        var scopes=new ArrayList<>(available);
        scopes.addAll(jdbc.query("""
                SELECT dept_code,dept_name FROM sys_department
                WHERE dept_code=? AND status='ACTIVE'
                """,(rs,n)->new Scope(rs.getString(1)+"/GENERAL",rs.getString(2)+" · 通用",rs.getString(1),"GENERAL"),ctx.getDepotId()));
        return scopes;
    }

    public Scope requireScope(UserContext ctx, String id) {
        return scopes(ctx).stream().filter(s -> s.id().equals(id)).findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.PERM_DEPOT_DENIED, "数据域已失效，请重新选择"));
    }

    public OntoObjectRecord incident(UserContext ctx, Scope scope, String code) {
        OntoObjectRecord record = ledger.findByCode(code, ctx, true);
        if (!"Incident".equals(record.getObjectTypeCode()) || !scope.depotId().equals(record.getDepotId())
                || !scope.industryDomain().equals(record.getIndustryDomain())) {
            throw new BizException(ErrorCode.NOT_FOUND, "当前数据域未找到该事件");
        }
        if ("DEMO_RESET".equals(record.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "该轮演示已重置，请刷新后打开新的演示事件");
        }
        return record;
    }

    public List<Map<String, Object>> assignees(Scope scope) {
        return users.listUserOptions(scope.depotId(), "FIELD_MECHANIC").stream()
                .filter(u -> scope.depotId().equals(u.get("deptCode"))).toList();
    }

    public List<Map<String,Object>> todos(Scope scope, UserContext ctx) {
        return jdbc.queryForList("""
            SELECT t.title, t.related_instance_code AS "instanceCode" FROM handover_todo t
            JOIN onto_object_instance i ON i.instance_code=t.related_instance_code
            WHERE t.status='PENDING' AND i.depot_id=? AND i.industry_domain=? AND t.assignee_code=?
            AND (? OR i.owner_id=?) ORDER BY t.id DESC
            """, scope.depotId(), scope.industryDomain(), ctx.getUserCode(),
                !"OWNER_ONLY".equals(ctx.getRowScopeMode()), ctx.getUserCode());
    }

    @org.springframework.transaction.annotation.Transactional(readOnly=true,
            isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Map<String,Object> detail(Scope scope, String code, UserContext ctx) {
        OntoObjectRecord event = incident(ctx,scope,code);
        Map<String,Object> graph = ontology.getGraphForInstance(code,ctx);
        String action="OPEN".equals(event.getStatus())?"ACTION_DISPATCH_WORKORDER":"ACTION_REPAIR_FEEDBACK";
        var rules=actionRules.load(action,"Incident",scope.industryDomain(),false);
        if ("TRANSIT".equals(scope.industryDomain()) && "OPEN".equals(event.getStatus())) {
            var internal=ledger.findByCode(code,ctx,false);
            @SuppressWarnings("unchecked")
            var nodes=(List<Map<String,Object>>)graph.get("nodes");
            for (var node:nodes) {
                if (!"asset".equals(node.get("category")) || !"STANDBY".equals(node.get("status"))) continue;
                try {
                    double soc=ActionRules.soc(Objects.toString(node.get("soc"),""));
                    actionRules.previewVehicle(rules,internal,Map.of("planId","PLAN_A","backupVehicleSoc",soc,
                            "backupAssetCode",node.get("id")),ctx);
                } catch (BizException ex) {
                    node.put("status","INELIGIBLE");
                    node.put("subtitle",node.get("subtitle")+" · 不可选："+ex.getMessage());
                }
            }
        }
        List<Map<String,Object>> timeline = jdbc.queryForList("""
              SELECT trace_id AS "traceId", detail_message AS detail, created_at AS time, operator_name AS operator, event_type AS type
              FROM audit_event_log WHERE target_resource=? AND (depot_id=? OR event_type='GROUP_SUPERVISE') ORDER BY id DESC LIMIT 30
              """, "ONTO_INST:"+code, scope.depotId());
        String priority = jdbc.queryForObject("SELECT properties->>'priority' FROM onto_object_instance WHERE instance_code=?",String.class,code);
        boolean dispatch = event.getAuthorizedActions().contains("ACTION_DISPATCH_WORKORDER") && !ctx.isSodReadonly();
        return Map.of("graph",graph,"timeline",timeline,"priority",priority == null ? "" : priority,
                "assignees",dispatch ? assignees(scope).stream().map(u->Map.of("userCode",u.get("userCode"),"displayName",u.get("displayName"))).toList() : List.of(),
                "ruleFingerprint",ActionRules.fingerprint(rules),"plans",plans(event));
    }

    public List<Map<String,Object>> plans(OntoObjectRecord event) {
        List<Map<String,Object>> result = new ArrayList<>();
        Map<String,Object> facts = new HashMap<>(event.getProperties());
        facts.put("severity",event.getSeverity());
        for (var strategy : ontology.listSimulationStrategies()) {
            if (!event.getIndustryDomain().equals(strategy.get("industryDomain")) || !"ACTIVE".equals(strategy.get("status"))) continue;
            String type = String.valueOf(strategy.get("triggerObjectType"));
            if (!type.equals(event.getObjectTypeCode()) && !("WaterPump".equals(type) && "WATER".equals(event.getIndustryDomain()))) continue;
            if (!(strategy.get("strategyConfig") instanceof Map<?,?> cfg) || !(cfg.get("plans") instanceof List<?> rows)) continue;
            for (Object item : rows) {
                if (!(item instanceof Map<?,?> p) || p.get("planId")==null || p.get("title")==null) continue;
                if ("TRANSIT".equals(event.getIndustryDomain()) && !"ACTION_DISPATCH_WORKORDER".equals(p.get("bindAction"))) continue;
                List<Map<String,String>> metrics = new ArrayList<>();
                if (p.get("metrics") instanceof List<?> values) {
                    for (Object value : values) {
                        if (!(value instanceof Map<?,?> m)) continue;
                        Object v = spel.evaluateValue(String.valueOf(m.get("expr")),Map.of("incident",facts,"row",facts));
                        metrics.add(Map.of("label",Objects.toString(m.get("label"),"指标"),"value", v instanceof Number ? v.toString() : "待核对",
                                "unit",Objects.toString(m.get("unit"),"")));
                    }
                }
                result.add(Map.of("planId",p.get("planId"),"title",p.get("title"),"metrics",metrics));
            }
            if (!result.isEmpty()) break;
        }
        return result;
    }
}
