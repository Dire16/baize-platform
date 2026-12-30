package com.baize.audit;

import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class AuditReviewService {
    private final NamedParameterJdbcTemplate db;
    private final AuditLogService audit;
    private final ObjectMapper json;

    private Map<String,Object> scope(UserContext ctx) {
        var p=new HashMap<String,Object>();
        p.put("global",ctx.hasAllScope(ctx.getAllowedDepotIds()));
        p.put("sites",ctx.getAllowedDepotIds().isEmpty()?List.of(""):ctx.getAllowedDepotIds());
        p.put("anySource",ctx.hasAllScope(ctx.getAllowedDatasources()));
        p.put("sources",ctx.getAllowedDatasources().isEmpty()?List.of(""):ctx.getAllowedDatasources());
        p.put("self",ctx.getUserCode());
        p.put("owner","OWNER_ONLY".equals(ctx.getRowScopeMode()));
        return p;
    }

    private static final String VISIBLE="""
        (:global OR i.depot_id IN (:sites)) AND (NOT :owner OR i.owner_id=:self)
        AND (:anySource OR CASE WHEN i.object_type_code='LeaveRequest' THEN 'DS_MOCK_OA'
                           WHEN i.industry_domain='TRANSIT' THEN 'DS_HOSTED_BUS'
                           WHEN i.industry_domain='WATER' THEN 'DS_WATER_SCADA'
                           ELSE 'DS_'||i.industry_domain END IN (:sources))
        """;
    private static final String CASES="""
        SELECT i.instance_code AS code,i.title,i.status,i.severity,i.depot_id AS depot,i.depot_name AS site,
               i.industry_domain AS domain,i.object_type_code AS kind,i.external_ref_no AS reference,
               (SELECT domain_name FROM sys_industry_domain WHERE domain_code=i.industry_domain) AS "domainName",
               i.created_at AS started,i.updated_at AS updated,i.source_mode AS source
        FROM onto_object_instance i
        WHERE (i.object_type_code='Incident' OR left(i.instance_code,4)='REQ-') AND
        """+VISIBLE;
    private static final String LOGS="""
        SELECT l.id,l.trace_id AS "traceId",l.operator_code AS "operatorCode",l.operator_name AS "operatorName",
               l.operator_role AS "operatorRole",l.depot_id AS "depotId",l.created_at AS "createdAt",
               l.event_type AS "eventType",l.target_resource AS "targetResource",l.detail_message AS "detailMessage",
               i.title AS "resourceName",
               COALESCE(l.snapshot_payload->'_allRuleVersions',l.snapshot_payload->'ruleVersions','{}'::jsonb)::text AS versions,
               l.decision_result AS "decisionResult",l.deny_code AS "denyCode",l.cited_rule_codes::text AS "citedRuleCodes",
               COALESCE(l.snapshot_payload->>'_deptName',d.dept_name,l.depot_id) AS department,
               COALESCE(l.snapshot_payload->'_roleCodes',jsonb_build_array(l.operator_role))::text AS roles,
               CASE WHEN i.object_type_code='Incident' OR left(i.instance_code,4)='REQ-' THEN i.instance_code END AS code
        FROM audit_event_log l LEFT JOIN sys_department d ON d.dept_code=l.depot_id
        LEFT JOIN onto_object_instance i ON i.instance_code=CASE WHEN left(l.target_resource,10)='ONTO_INST:'
           THEN substr(l.target_resource,11) ELSE l.target_resource END
        WHERE (i.instance_code IS NOT NULL AND
        """+VISIBLE+"""
          OR i.instance_code IS NULL AND (:global OR l.depot_id IN (:sites) OR l.operator_code=:self)
             AND (NOT :owner OR l.operator_code=:self))
        """;

    public List<Map<String,Object>> recent(UserContext ctx,int limit) {
        var p=scope(ctx);
        p.put("lim",Math.max(1,Math.min(limit,100)));
        return db.queryForList(LOGS+" ORDER BY l.created_at DESC,l.id DESC LIMIT :lim",p);
    }

    private Map<String,Object> paginate(String sql, String order, Map<String,Object> p,int page,int size) {
        return paginate(sql,order,p,page,size,row -> {});
    }

    private Map<String,Object> paginate(String sql,String order,Map<String,Object> p,int page,int size,
                                         java.util.function.Consumer<Map<String,Object>> prepare) {
        long total=db.queryForObject("SELECT count(*) FROM ("+sql+") filtered",p,Long.class);
        long actual=Math.min(Math.max(1,page),Math.max(1,(total+size-1)/size));
        p.put("offset",(actual-1)*size);
        p.put("lim",size);
        var response=new LinkedHashMap<String,Object>();
        var items=db.queryForList(sql+" ORDER BY "+order+" LIMIT :lim OFFSET :offset",p);
        items.forEach(prepare);
        response.put("items",items);
        response.put("total",total);
        response.put("page",actual);
        response.put("size",size);
        return response;
    }

    public Map<String,Object> cases(UserContext ctx,String q,String depot,String status,int page) {
        var p=scope(ctx);
        p.put("q",q.strip());
        p.put("depot",depot);
        p.put("status",status);
        var result=paginate(CASES+"""
            AND (:depot='' OR i.depot_id=:depot) AND (:status='' OR i.status=:status)
            AND (:q='' OR strpos(lower(concat_ws(' ',i.instance_code,i.title,i.external_ref_no,i.depot_name)),lower(:q))>0
                OR EXISTS (SELECT 1 FROM audit_event_log a WHERE a.target_resource IN (i.instance_code,'ONTO_INST:'||i.instance_code)
                  AND a.trace_id=:q))
            ""","updated DESC,code",p,page,20);
        result.put("sites",sites(p));
        result.put("statuses",db.queryForList("SELECT DISTINCT status FROM ("+CASES+") c ORDER BY status",p,String.class));
        return result;
    }

    private List<Map<String,Object>> sites(Map<String,Object> p) {
        return db.queryForList("SELECT depot,max(site) AS site FROM ("+CASES+") c GROUP BY depot ORDER BY depot",p);
    }

    private Map<String,Object> one(Map<String,Object> p,String code,boolean lock) {
        p.put("code",code);
        var rows=db.queryForList(CASES+" AND i.instance_code=:code"+(lock?" FOR UPDATE":""),p);
        if(rows.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND,"事件不存在或不在当前监管范围内");
        return rows.get(0);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> replay(UserContext ctx,String code) {
        var p=scope(ctx);
        var item=one(p,code,false);
        var logs=db.queryForList("""
            SELECT trace_id AS trace,created_at AS time,event_type AS type,operator_name AS operator,
                   operator_role AS role,operator_code AS account,detail_message AS detail,decision_result AS result,
                   cited_rule_codes::text AS rules,snapshot_payload::text AS evidence,diff_payload::text AS changes,
                   t1_alert_at AS t1,t2_accepted_at AS t2,t3_submitted_at AS t3,t4_approved_at AS t4
            FROM audit_event_log l WHERE target_resource IN (:code,'ONTO_INST:'||:code)
               OR (event_type='QUERY_TRACE' AND target_resource='WORKSPACE_DECISION:FORM'
                 AND EXISTS (SELECT 1 FROM audit_event_log a WHERE a.target_resource='ONTO_INST:'||:code
                    AND a.operator_code=l.operator_code AND a.snapshot_payload->>'decisionTrace'=l.trace_id))
            ORDER BY created_at,id
            """,p);
        var versions = new HashMap<String,Integer>();
        var staff = new HashSet<String>();
        var assets = new HashSet<String>();
        for(var row:logs) {
            try {
                var raw=json.readTree((String)row.remove("evidence"));
                var fields=new LinkedHashMap<String,Object>();
                for(String k:List.of("initialTitle","status","severity","fromStatus","actionCode","decisionTrace","dispatchMode",
                        "modelId","modelName","reasoningEffort","plans","planId","priority","resource","assigneeCode","receiptNo",
                        "_deptName","_roleCodes","draft","scopeId","calls")) {
                    if(raw.has(k)) fields.put(k,raw.get(k));
                }
                row.put("data",fields);
                var rules=json.readTree((String)row.get("rules"));
                row.put("rules",rules);
                var recorded=raw.has("_allRuleVersions")?raw.path("_allRuleVersions"):raw.path("ruleVersions");
                row.put("ruleKeys",ruleKeys(rules,recorded,versions));
                for(var data:List.of(raw,raw.path("draft"))) {
                    if (data.hasNonNull("assigneeCode")) staff.add(data.get("assigneeCode").asText());
                    if (data.hasNonNull("resource")) assets.add(data.get("resource").asText());
                }
                var changes=json.readTree((String)row.remove("changes"));
                for(String side:List.of("before","after")) {
                    if(changes.path("assigneeCode").hasNonNull(side)) staff.add(changes.path("assigneeCode").get(side).asText());
                    if(changes.path("resource").hasNonNull(side)) assets.add(changes.path("resource").get(side).asText());
                }
                var diff=new LinkedHashMap<String,Object>();
                for(String k:List.of("planId","priority","resource","assigneeCode"))
                    if(changes.has(k)) diff.put(k,changes.get(k));
                row.put("changes",diff);
            } catch(java.io.IOException e) {throw new BizException(ErrorCode.INTERNAL_ERROR,"审计快照解析失败");}
        }
        var todos=db.queryForList("""
            SELECT title,missing_field_name AS field,status,created_at AS started,resolved_at AS resolved
            FROM handover_todo WHERE related_instance_code=:code ORDER BY created_at,id
            """,p);
        var names=ruleNames(ctx,versions);
        // Enrich only the identifiers actually present in this authorized replay, within its depot.
        if(!staff.isEmpty()) db.query("""
            SELECT user_code,display_name,role_name FROM sys_user_org
            WHERE user_code IN (:staff) AND depot_id=:site
            """,Map.of("staff",staff,"site",item.get("depot")),rs->{
                names.put(rs.getString(1),Map.of("title",rs.getString(2),"kind","人员",
                        "description",item.get("site")+" · "+rs.getString(3)));
            });
        if(!assets.isEmpty()) db.query("""
            SELECT instance_code, title FROM onto_object_instance WHERE object_type_code='Asset'
              AND instance_code IN (:assets) AND depot_id=:site AND industry_domain=:domain
            """,Map.of("assets",assets,"site",item.get("depot"),"domain",item.get("domain")),rs->{
                names.put(rs.getString(1),Map.of("title",rs.getString(2),"kind","调配资源",
                        "description","本次方案涉及的场站资源。名称来自资产台账。"));
            });
        return Map.of("item",item,"logs",logs,"todos",todos,"names",names);
    }

    private Map<String,String> ruleKeys(JsonNode rules,JsonNode recorded,Map<String,Integer> versions) {
        var keys=new LinkedHashMap<String,String>();
        for(var rule:rules) {
            String id=rule.asText();
            int version=recorded.path(id).asInt(0);
            String key=version>0?id+"@"+version:id;
            keys.put(id,key);
            versions.put(key,version);
        }
        return keys;
    }

    /** Missing versions show only a current reference. Never substitute current text for a missing snapshot. */
    private Map<String,Object> ruleNames(UserContext ctx,Map<String,Integer> versions) {
        Map<String,Object> names=new LinkedHashMap<>();
        if (versions.isEmpty()) return names;
        var codes=versions.keySet().stream().map(k->k.split("@",2)[0]).distinct().toList();
        var historical=versions.values().stream().filter(v->v>0).distinct().toList();
        db.query("""
            SELECT r.rule_code,r.kb_id,r.rule_version,r.rule_name,r.original_text,r.doc_ref_no,true AS live
            FROM rule_definition r WHERE r.rule_code IN (:codes)
            UNION ALL
            SELECT r.rule_code,h.snapshot->>'kb_id',h.version,h.snapshot->>'rule_name',
                   h.snapshot->>'original_text',h.snapshot->>'doc_ref_no',false AS live
            FROM rule_definition r JOIN rule_revision h ON h.rule_id=r.id
            WHERE r.rule_code IN (:codes) AND h.version IN (:versions)
            """,Map.of("codes",codes,"versions",historical.isEmpty()?List.of(-1):historical),rs->{
                if (!ctx.hasAllScope(ctx.getAllowedKbIds()) && !ctx.getAllowedKbIds().contains(rs.getString(2))) return;
                String code=rs.getString(1);
                int version=rs.getInt(3);
                var info=Map.of("title",rs.getString(4),"kind","业务规章","description",Objects.toString(rs.getString(5),""),
                        "source",Objects.toString(rs.getString(6),""),"version",version,"code",code);
                if (versions.containsKey(code+"@"+version)) names.put(code+"@"+version,info);
                if (rs.getBoolean(7) && versions.containsKey(code)) {
                    var current=new HashMap<String,Object>(info);
                    current.put("currentOnly",true);
                    names.put(code,current);
                }
            });
        return names;
    }

    @Transactional
    public Map<String,Object> supervise(UserContext ctx,String code,String note) {
        if(note==null||note.isBlank()||note.length()>200)throw new BizException(ErrorCode.BAD_REQUEST,"请填写 1 到 200 字督办要求");
        var p=scope(ctx);
        var item=one(p,code,true);
        if(!"Incident".equals(item.get("kind"))||!Set.of("OPEN","DISPATCHING","IN_PROGRESS").contains(item.get("status")))
            throw new BizException(ErrorCode.CONFLICT,"仅可督办未关闭的事件");
        var detail=ctx.getDisplayName()+" 发起督办 · "+note.strip();
        p.put("detail",detail);
        if(Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM audit_event_log WHERE target_resource='ONTO_INST:'||:code
                AND event_type='GROUP_SUPERVISE' AND operator_code=:self AND detail_message=:detail
                AND created_at>now()-interval '1 minute')
            """,p,Boolean.class)))throw new BizException(ErrorCode.CONFLICT,"该督办已登记，请勿重复提交");
        return Map.of("trace",audit.recordAllowed(ctx,"GROUP_SUPERVISE","ONTO_INST:"+code,detail,
                List.of(),Map.of("status",item.get("status"),"instanceCode",code)));
    }

    public Map<String,Object> ledger(UserContext ctx,Map<String,String> filters,int page) {
        var p=scope(ctx);
        for(String key:List.of("q","dept","role","operator","category","reason"))
            p.put(key,filters.getOrDefault(key,"").strip());
        var base=LOGS+"""
            AND (:dept='' OR l.depot_id=:dept OR :dept=ANY(string_to_array(d.ancestors,',')))
            AND (:role='' OR l.operator_role=:role OR jsonb_exists(l.snapshot_payload->'_roleCodes',:role))
            AND (:operator='' OR l.operator_code=:operator)
            AND (:q='' OR strpos(lower(concat_ws(' ',l.operator_name,l.operator_code,l.target_resource,
                                    l.detail_message,l.trace_id,l.deny_code)),lower(:q))>0)
            """;
        var sql=base+"""
            AND (:reason='' OR l.deny_code=:reason)
            AND (:category='' OR :category='blocked' AND l.event_type='PERM_INTERCEPT'
                OR :category='login' AND l.event_type='AUTH_FAILURE'
                OR :category='iam' AND left(l.event_type,4)='IAM_'
                OR :category='action' AND l.event_type IN ('ACTION_EXEC','GROUP_SUPERVISE'))
            """;
        var cited=new HashMap<String,Integer>();
        var result=paginate(sql,"l.created_at DESC,l.id DESC",p,page,30,row->{
            try {
                var rules=json.readTree(Objects.toString(row.get("citedRuleCodes"),"[]"));
                var versions=json.readTree((String)row.remove("versions"));
                row.put("ruleKeys",ruleKeys(rules,versions,cited));
            } catch (java.io.IOException e) {
                throw new BizException(ErrorCode.INTERNAL_ERROR,"规章引用解析失败");
            }
        });
        result.put("names",ruleNames(ctx,cited));
        result.put("counts",db.queryForMap("""
            SELECT count(*) AS total,count(*) FILTER(WHERE "eventType"='PERM_INTERCEPT') AS blocked,
                count(*) FILTER(WHERE "eventType"='AUTH_FAILURE') AS login,
                count(*) FILTER(WHERE "denyCode"='ACCOUNT_LOCKED') AS locked
            FROM (
            """+base+") b",p));
        result.put("ranking",db.queryForList("""
            SELECT "operatorCode" AS code,max("operatorName") AS name,count(*) AS hits FROM (
            """+base+") b WHERE \"eventType\"='PERM_INTERCEPT' GROUP BY 1 ORDER BY hits DESC,code LIMIT 5",p));
        result.put("reasons",db.queryForList("""
            SELECT "denyCode" AS code,count(*) AS hits FROM (
            """+base+") b WHERE \"eventType\"='PERM_INTERCEPT' GROUP BY 1 ORDER BY hits DESC,code",p));
        result.put("roles",db.queryForList("""
            SELECT DISTINCT role FROM (
                SELECT "operatorRole" AS role FROM (
            """+LOGS+") b UNION SELECT jsonb_array_elements_text(roles::jsonb) FROM ("+LOGS+") b) r ORDER BY role",p,String.class));
        result.put("departments",db.queryForList("""
            SELECT dept_code AS code,dept_name AS name,parent_code AS parent FROM sys_department
            WHERE :global OR dept_code IN (:sites) OR dept_code IN
                (SELECT unnest(string_to_array(ancestors,',')) FROM sys_department WHERE dept_code IN (:sites))
            ORDER BY sort_order,id
            """,p));
        return result;
    }

    // Consecutive cohorts use the same observation window. Missing or unordered stages remain null.
    public Map<String,Object> performance(UserContext ctx,int days,String depot) {
        if(!Set.of(7,30,90).contains(days))throw new BizException(ErrorCode.BAD_REQUEST,"请选择 7、30 或 90 天");
        var p=scope(ctx);
        p.put("days",days);
        p.put("depot",depot);
        String stages="""
            WITH cases AS (
            """+CASES+"""
                AND i.object_type_code='Incident' AND i.status<>'DEMO_RESET' AND (:depot='' OR i.depot_id=:depot)
                AND i.created_at BETWEEN now()-2*:days*interval '1 day' AND now()
            ), stages AS (
                SELECT c.code,c.title,c.site,c.status,c.started,
                  min(a.created_at) FILTER(WHERE a.event_type='QUERY_TRACE' AND a.snapshot_payload->>'planId'<>'') AS suggested,
                  min(a.created_at) FILTER(WHERE a.snapshot_payload->>'actionCode'='ACTION_DISPATCH_WORKORDER') AS sent,
                  min(a.created_at) FILTER(WHERE a.snapshot_payload->>'actionCode'='ACTION_REPAIR_FEEDBACK'
                    AND a.snapshot_payload->>'status'='CLOSED') AS closed,
                  bool_or(a.snapshot_payload->>'actionCode'='ACTION_DISPATCH_WORKORDER'
                    AND jsonb_array_length(a.cited_rule_codes)>0) AS checked,
                  bool_or(a.snapshot_payload->>'actionCode'='ACTION_DISPATCH_WORKORDER'
                    AND a.snapshot_payload->>'decisionTrace' IS NOT NULL) AS compared,
                  bool_or(a.snapshot_payload->>'actionCode'='ACTION_DISPATCH_WORKORDER'
                    AND a.diff_payload<>'{}'::jsonb) AS edited
                FROM cases c LEFT JOIN audit_event_log a ON a.target_resource='ONTO_INST:'||c.code
                  AND a.decision_result='ALLOWED' AND a.created_at>=c.started
                  AND a.created_at<least(now(),c.started+:days*interval '1 day')
                GROUP BY c.code,c.title,c.site,c.status,c.started
            ), measured AS (
                SELECT *,started>=now()-:days*interval '1 day' AS current_period,
                    extract(epoch from sent-started) AS dispatch,
                    extract(epoch from closed-started) AS duration
                FROM stages
            )
            """;
        var rows=db.queryForList(stages+"""
            SELECT code,title,site,status,started,suggested,sent,closed,dispatch,duration
            FROM measured WHERE current_period
            ORDER BY COALESCE(duration,CASE WHEN status<>'CLOSED' THEN extract(epoch from now()-started) END) DESC NULLS LAST,code LIMIT 100
            """,p);
        var stats=db.queryForList(stages+"""
            SELECT current_period AS present,count(*) AS samples,count(sent) AS dispatched,count(closed) AS completed,
                count(*) FILTER(WHERE status NOT IN ('CLOSED','COMPLETED')) AS active,
                count(*) FILTER(WHERE checked) AS checked,count(*) FILTER(WHERE compared) AS compared,
                count(*) FILTER(WHERE compared AND edited) AS edited,
                percentile_cont(0.5) WITHIN GROUP (ORDER BY dispatch) AS dispatch,
                percentile_cont(0.5) WITHIN GROUP (ORDER BY duration) AS duration
            FROM measured GROUP BY current_period
            """,p);
        var historical=db.queryForList("""
            SELECT i.instance_code AS code,i.title,l.trace_id AS trace,l.t1_alert_at AS alert,
                   l.t2_accepted_at AS accepted,l.t3_submitted_at AS submitted,l.t4_approved_at AS approved
            FROM onto_object_instance i JOIN audit_event_log l ON l.target_resource IN (i.instance_code,'ONTO_INST:'||i.instance_code)
            WHERE l.t1_alert_at BETWEEN now()-:days*interval '1 day' AND now()
              AND (:depot='' OR i.depot_id=:depot) AND
            """+VISIBLE+" ORDER BY l.t1_alert_at DESC LIMIT 100",p);
        return Map.of("sites",sites(p),"items",rows,"stats",stats,"historical",historical,"asOf",java.time.Instant.now());
    }
}
