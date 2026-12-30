package com.baize.action;

import com.baize.adapter.HostedLedgerAdapter;
import com.baize.adapter.OntoObjectRecord;
import com.baize.agent.WorkspaceService;
import com.baize.agent.WorkspaceService.Scope;
import com.baize.audit.AuditLogService;
import com.baize.common.*;
import com.baize.ontology.OntologyKernelService;
import com.baize.rule.SpelRuleEngine;
import com.baize.rule.ActionRules;
import com.baize.security.UserContext;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import com.baize.agent.WorkspaceCatalog;
import com.baize.agent.WorkspaceForm;
import com.baize.adapter.WorkspaceConnector;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

@Service
@RequiredArgsConstructor
public class WorkspaceActionService {
    private final WorkspaceService workspace;
    private final HostedLedgerAdapter ledger;
    private final JdbcTemplate jdbc;
    private final OntologyKernelService ontology;
    private final AuditLogService audit;
    private final SpelRuleEngine spel;
    private final ActionRules actionRules;
    private final ObjectMapper json;
    private final WorkspaceCatalog catalog;
    private final WorkspaceConnector connector;

    public record Request(String actionCode, String targetDepotId, String applicantCode, boolean checkOnly,
                          String scopeId, String instanceCode, String requestId, String decisionTrace, Map<String,String> formData) {}

    @Transactional
    public Map<String,Object> execute(UserContext ctx, Scope scope, Request r) {
        if (r.formData()==null || r.requestId()==null || !r.requestId().matches("[a-zA-Z0-9-]{12,64}")) {
            throw new BizException(ErrorCode.BAD_REQUEST,"请先核对表单再提交");
        }
        String key = ctx.getUserCode()+":"+r.requestId();
        String hash = UUID.nameUUIDFromBytes((r.actionCode()+r.scopeId()+r.instanceCode()+new TreeMap<>(r.formData()))
                .getBytes(StandardCharsets.UTF_8)).toString();
        // Serialize retries across application instances. Receipt and business change commit together.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> { }, key);
        var previous = jdbc.queryForList("""
                SELECT trace_id, snapshot_payload::text AS payload FROM audit_event_log
                WHERE operator_code=? AND event_type='ACTION_EXEC' AND snapshot_payload->>'requestId'=? LIMIT 1
                """,ctx.getUserCode(),r.requestId());
        if (!previous.isEmpty()) {
            Map<String,Object> receipt;
            try { receipt=json.readValue((String)previous.get(0).get("payload"),new TypeReference<>(){}); }
            catch (Exception e) { throw new BizException(ErrorCode.CONFLICT,"无法核实上次办理结果"); }
            if (!hash.equals(receipt.get("requestHash"))) throw new BizException(ErrorCode.CONFLICT,"该提交已处理，请重新查询");
            receipt.keySet().removeIf(k->k.startsWith("_"));
            receipt.put("traceId",previous.get(0).get("trace_id"));
            return receipt;
        }
        var definitions = jdbc.queryForList("""
                SELECT target_object_type, sod_forbidden_roles::text AS denied FROM action_definition
                WHERE action_code=? AND status='ACTIVE' FOR SHARE
                """,r.actionCode());
        if (definitions.isEmpty() || ctx.getRoleCodes().stream().anyMatch(role ->
                definitions.get(0).get("denied").toString().contains("\""+role+"\""))) {
            throw new BizException(ErrorCode.PERM_ACTION_DENIED,"当前岗位不可办理该动作");
        }
        String id = UUID.randomUUID().toString().substring(0,12).toUpperCase(Locale.ROOT);
        var receipt = new LinkedHashMap<String,Object>();
        receipt.put("requestId",r.requestId());
        receipt.put("requestHash",hash);
        receipt.put("scopeId",scope.id());
        receipt.put("actionCode",r.actionCode());
        List<String> rules=new ArrayList<>();
        var versions=new LinkedHashMap<String,Integer>();
        OntoObjectRecord updated;
        String detail;
        String typeCode=definitions.get(0).get("target_object_type").toString();
        var type=catalog.load(ctx,scope).get(typeCode);
        if (type==null) throw new BizException(ErrorCode.PERM_ACTION_DENIED,"当前数据域不可办理该业务");
        var action=type.requireAction(r.actionCode());
        List<ActionRules.Rule> effective=action.specialized()
                ?actionRules.load(r.actionCode(),"Incident",scope.industryDomain(),true):List.of();
        // A manually opened dispatch form has no model trace. Compare the rules it displayed
        // with the locked version and still validate the actual vehicle and assignee below.
        if ("ACTION_DISPATCH_WORKORDER".equals(r.actionCode()) && r.formData().containsKey("ruleFingerprint")) {
            if (!ActionRules.fingerprint(effective).equals(r.formData().get("ruleFingerprint"))) {
                throw new BizException(ErrorCode.CONFLICT,"派单规章已更新，请关闭表单后重新打开并核对");
            }
        }
        if (r.decisionTrace()!=null && !r.decisionTrace().isBlank()) {
            var snapshots=jdbc.queryForList("""
                SELECT snapshot_payload::text FROM audit_event_log
                WHERE trace_id=? AND operator_code=? AND event_type='QUERY_TRACE'
                  AND snapshot_payload->>'scopeId'=? AND snapshot_payload->>'action'=?
                  AND COALESCE(snapshot_payload->>'instanceCode','')=?
                """,String.class,r.decisionTrace(),ctx.getUserCode(),scope.id(),r.actionCode(),
                    action.specialized()?r.instanceCode():"");
            if (snapshots.size()!=1) throw new BizException(ErrorCode.CONFLICT,"建议与当前事件或操作人不匹配，请重新生成建议");
            if(action.specialized()) {
                try {
                    var fingerprint=json.readTree(snapshots.get(0)).path("ruleFingerprint");
                    if(fingerprint.isTextual() && !ActionRules.fingerprint(effective).equals(fingerprint.asText()))
                        throw new BizException(ErrorCode.CONFLICT,"规章已变更，请重新生成建议并确认");
                } catch(java.io.IOException ex) { throw new BizException(ErrorCode.CONFLICT,"建议版本不可读"); }
            }
            receipt.put("decisionTrace",r.decisionTrace());
            if ("ACTION_DISPATCH_WORKORDER".equals(r.actionCode())) {
                var changes=new LinkedHashMap<String,Object>();
                try {
                    var draft=json.readTree(snapshots.get(0)).path("draft");
                    for (String field:List.of("planId","resource","priority","assigneeCode")) {
                        String before=draft.path(field).asText("");
                        String after="resource".equals(field)&&!"PLAN_A".equals(r.formData().get("planId"))
                                ? "" : Objects.toString(r.formData().get(field),"");
                        if (!before.equals(after)) changes.put(field, Map.of("before",before,"after",after));
                    }
                } catch (java.io.IOException e) {throw new BizException(ErrorCode.CONFLICT,"建议快照不可读");}
                receipt.put("changes",changes);
            }
        }
        if (!action.specialized()) {
            var form=WorkspaceForm.validate(action,r.formData());
            boolean leave="LeaveRequest".equals(typeCode);
            boolean external="HTTP_REST".equals(action.mode());
            if (leave && !external || !external && !"HOSTED_LEDGER".equals(action.mode()))
                throw new BizException(ErrorCode.BAD_REQUEST,"该动作尚未配置正式办理接口");
            String depot=leave?ctx.getDepotId():scope.depotId();
            if (leave) {
                if (!depot.equals(scope.depotId())) throw new BizException(ErrorCode.BAD_REQUEST,"请切换至本人所属部门申请");
                if (!action.dateRange() || !form.containsKey("leaveType") || !action.rules().contains("RULE-OA-03"))
                    throw new BizException(ErrorCode.BAD_REQUEST,"请联系管理员核对请假表单和排班规则配置");
                form.put("applicantCode",ctx.getUserCode());
            }
            var submission=new WorkspaceConnector.Submission(action.connector(),typeCode,r.actionCode(),depot,
                    UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString(),form);
            var facts=new LinkedHashMap<>(form);
            if (leave) {
                String handover=Objects.toString(form.get("handoverPerson"),"");
                if (ctx.getUserCode().equals(handover)) throw new BizException(ErrorCode.BAD_REQUEST,"交接人不能是本人");
                var check=connector.check(submission,ctx);
                if (!check.path("hasShiftConflict").isBoolean()) throw WorkspaceConnector.checkFailed();
                facts.put("hasShiftConflict",check.path("hasShiftConflict").booleanValue());
                facts.put("handoverPerson",handover);
                if (!handover.isEmpty() && !check.path("handoverValid").asBoolean(false))
                    throw new BizException(ErrorCode.RULE_VIOLATION,"交接人未通过排班校验，请核对工号");
            }
            var bound = new LinkedHashSet<>(action.rules());
            actionRules.load(action.actionCode(),typeCode,leave?"GENERAL":scope.industryDomain(),true)
                    .forEach(rule->bound.add(rule.code()));
            rules.addAll(checkFormRules(List.copyOf(bound),facts,ctx));
            var ack=external?connector.submit(submission,ctx):null;
            String status=external?ack.status():"CREATED";
            detail=action.actionName()+" · "+switch(status) {
                case "APPROVED" -> "审批已通过";
                case "COMPLETED" -> "办理成功";
                case "CREATED" -> "已保存到本地台账";
                default -> "申请提交成功，等待审批";
            };
            updated=ledger.createInstance("REQ-"+id,typeCode,leave?"GENERAL":scope.industryDomain(),action.actionName(),
                    status,"LOW",depot,leave?ctx.getDepotName():scope.name(),ctx.getUserCode(),action.mode(),
                    external?ack.reference():null,form,ctx);
        } else {
            if (r.instanceCode()==null) throw new BizException(ErrorCode.BAD_REQUEST,"请选择事件");
            workspace.incident(ctx,scope,r.instanceCode());
            jdbc.queryForList("SELECT id FROM onto_object_instance WHERE instance_code=? FOR UPDATE",r.instanceCode());
            workspace.incident(ctx,scope,r.instanceCode());
            // Only the server-side evaluator receives the unprojected event, never the model or the response.
            var event=ledger.findByCode(r.instanceCode(),ctx,false);
            if (ctx.isSodReadonly() || !event.getAuthorizedActions().contains(r.actionCode())) {
                throw new BizException(ErrorCode.PERM_ACTION_DENIED,"该事件不允许此操作");
            }
            receipt.put("fromStatus",event.getStatus());
            if ("ACTION_DISPATCH_WORKORDER".equals(r.actionCode())) {
                String assignee=required(r.formData(),"assigneeCode");
                var mechanic=workspace.assignees(scope).stream().filter(u->assignee.equals(u.get("userCode"))).findFirst()
                        .orElseThrow(()->new BizException(ErrorCode.BAD_REQUEST,"请选择同站在职维修员"));
                updated=dispatch(ctx,scope,r,event,effective,versions,id);
                boolean manual = r.decisionTrace()==null || r.decisionTrace().isBlank();
                receipt.put("dispatchMode",manual ? "MANUAL" : "ASSISTED");
                detail=(manual ? "人工派单给 " : "派单给 ")+mechanic.get("displayName")+" · "+("URGENT".equals(r.formData().get("priority"))?"特急":"高优")
                    +" · "+("PLAN_A".equals(r.formData().get("planId"))?"方案 A":"方案 B");
                receipt.put("assigneeCode",assignee);
                if ("PLAN_A".equals(r.formData().get("planId"))) receipt.put("resource",r.formData().get("resource"));
                receipt.put("priority",r.formData().get("priority"));
                receipt.put("planId",r.formData().get("planId"));
            } else if ("ACTION_REPAIR_FEEDBACK".equals(r.actionCode())) {
                updated=feedback(ctx,r,event,effective,versions);
                detail="CLOSED".equals(updated.getStatus())?"维修回填完成，工单已关闭":"已更新维修进度";
            } else throw new BizException(ErrorCode.BAD_REQUEST,"工作台暂不支持该操作");
        }
        rules.addAll(versions.keySet());
        var visibleVersions=new LinkedHashMap<>(versions);
        effective.stream().filter(rule->!rule.visible(ctx)).forEach(rule->visibleVersions.remove(rule.code()));
        receipt.put("ruleVersions",visibleVersions);
        if(visibleVersions.size()!=versions.size()) receipt.put("_allRuleVersions",versions);
        receipt.put("instanceCode",updated.getInstanceCode());
        receipt.put("receiptNo",Objects.requireNonNullElse(updated.getExternalRefNo(),updated.getInstanceCode()));
        receipt.put("status",updated.getStatus());
        receipt.put("detail",detail);
        String trace=audit.recordAllowed(ctx,"ACTION_EXEC","ONTO_INST:"+updated.getInstanceCode(),
                ctx.getDisplayName()+" · "+detail,rules,receipt);
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM audit_event_log WHERE trace_id=?)",Boolean.class,trace))) {
            throw new BizException(ErrorCode.INTERNAL_ERROR,"审计保存失败，请核实办理结果并保留原表单" );
        }
        receipt.remove("_allRuleVersions");
        receipt.put("traceId",trace);
        return receipt;
    }

    private OntoObjectRecord dispatch(UserContext ctx, Scope scope, Request req, OntoObjectRecord event,
                                      List<ActionRules.Rule> effective, Map<String,Integer> versions, String id) {
        if (!"OPEN".equals(event.getStatus())) throw new BizException(ErrorCode.CONFLICT,"已派单，请刷新后查看");
        var form=req.formData();
        String owner=required(form,"assigneeCode"), priority=required(form,"priority"), plan=required(form,"planId");
        if (!List.of("HIGH","URGENT").contains(priority)) {
            throw new BizException(ErrorCode.BAD_REQUEST,"请核对优先级");
        }
        if (!"TRANSIT".equals(scope.industryDomain()) || workspace.plans(event).stream().noneMatch(p->plan.equals(p.get("planId")))) {
            throw new BizException(ErrorCode.CONFLICT,"当前方案不可派单，请重新比选");
        }
        var changes=new LinkedHashMap<String,Object>();
        changes.put("priority",priority);
        changes.put("planId",plan);
        changes.put("notifySafety",Boolean.parseBoolean(form.get("notifySafety")));
        Map<String,Object> facts=new LinkedHashMap<>(changes);
        facts.put("assigneeCode",owner);
        var recovery=form.getOrDefault("estimatedRecoveryTime","").strip();
        facts.put("estimatedRecoveryTime",recovery.isEmpty()?null:recoveryTime(recovery));
        if ("PLAN_A".equals(plan)) {
            String resource=required(form,"resource");
            var available=jdbc.queryForList("""
                SELECT properties->>'socOrPressure' AS soc FROM onto_object_instance
                WHERE instance_code=? AND object_type_code='Asset' AND depot_id=? AND industry_domain=?
                AND status='STANDBY' FOR UPDATE
                """,resource,scope.depotId(),scope.industryDomain());
            if (available.isEmpty()) throw new BizException(ErrorCode.CONFLICT,"备用车已不可用，请重新选择");
            facts.put("backupVehicleSoc",ActionRules.soc(Objects.toString(available.get(0).get("soc"),"")));
            facts.put("backupAssetCode",resource);
            changes.put("backupAssetCode",resource);

        } else if (!"PLAN_B".equals(plan)) throw new BizException(ErrorCode.BAD_REQUEST,"当前方案只支持预览");
        versions.putAll(actionRules.enforce(effective,event,facts,ctx));
        if ("PLAN_A".equals(plan))
            jdbc.update("UPDATE onto_object_instance SET status='RESERVED',updated_at=NOW() WHERE instance_code=?",facts.get("backupAssetCode"));
        if (recovery.isEmpty()) {
            jdbc.update("""
                INSERT INTO handover_todo(todo_code,related_instance_code,depot_id,title,missing_field_name,assignee_code)
                VALUES(?,?,?,?,'estimatedRecoveryTime',?)
                ""","TD-"+id,event.getInstanceCode(),scope.depotId(),event.getTitle()+" · 补充恢复时间",owner);
        } else changes.put("estimatedRecoveryTime",facts.get("estimatedRecoveryTime"));
        return ledger.updateInstance(event.getInstanceCode(),null,"DISPATCHING",null,owner,"WO-"+id,changes,ctx);
    }

    private OntoObjectRecord feedback(UserContext ctx, Request req, OntoObjectRecord event,List<ActionRules.Rule> effective,Map<String,Integer> versions) {
        if (!ctx.getUserCode().equals(event.getOwnerId()) || !List.of("DISPATCHING","IN_PROGRESS").contains(event.getStatus())) {
            throw new BizException(ErrorCode.CONFLICT,"工单状态或责任人已变更");
        }
        var form=req.formData();
        String text=required(form,"repairProgress");
        var changes=new HashMap<String,Object>();
        changes.put("repairProgress",text);
        boolean close=Boolean.parseBoolean(form.get("close"));
        if (close) {
            String recovery=recoveryTime(required(form,"estimatedRecoveryTime"));
            if ("TRANSIT".equals(event.getIndustryDomain())) {
                var measurements=Map.<String,Object>of("busVoltageV",number(form,"busVoltageV"),"insulationMohm",number(form,"insulationMohm"));
                changes.putAll(measurements);
            }
            changes.put("estimatedRecoveryTime",recovery);
        }
        var facts=new LinkedHashMap<>(changes);
        facts.put("close",close);
        versions.putAll(actionRules.enforce(effective,event,facts,ctx));
        if (close) {
            jdbc.update("UPDATE handover_todo SET status='RESOLVED',resolved_at=NOW() WHERE related_instance_code=? AND status='PENDING' AND missing_field_name='estimatedRecoveryTime'",event.getInstanceCode());
            jdbc.update("""
                UPDATE onto_object_instance SET status='STANDBY',updated_at=NOW()
                WHERE status='RESERVED' AND object_type_code='Asset' AND depot_id=? AND instance_code=(
                  SELECT properties->>'backupAssetCode' FROM onto_object_instance WHERE instance_code=?)
                """,event.getDepotId(),event.getInstanceCode());
            if (Boolean.parseBoolean(form.get("saveAsExperience")) && event.getAuthorizedActions().contains("ACTION_EXP_SAVE")) {
                ontology.createExperience(Map.of("sourceInstanceCode",event.getInstanceCode(),"experienceTitle",event.getTitle(),"experienceContent",text),ctx);
            }
        }
        return ledger.updateInstance(event.getInstanceCode(),null,close?"CLOSED":"IN_PROGRESS",null,null,null,changes,ctx);
    }

    // Keep the originally distributed fields, but include hard rules introduced since distribution.
    public List<String> checkCollectionRules(String actionCode,List<String> snapshot,Map<String,Object> fields,UserContext ctx) {
        var targets=jdbc.queryForList("""
            SELECT a.target_object_type, t.industry_domain FROM action_definition a
            JOIN onto_object_type t ON t.type_code=a.target_object_type
            WHERE a.action_code=? AND a.status='ACTIVE' AND t.status='ACTIVE' FOR SHARE
            """,actionCode);
        if(targets.isEmpty()) throw new BizException(ErrorCode.CONFLICT,"该表单动作或本体已停用，请联系管理员");
        var target=targets.get(0);
        var bound=new LinkedHashSet<>(snapshot);
        actionRules.load(actionCode,(String)target.get("target_object_type"),(String)target.get("industry_domain"),true)
                .forEach(rule->bound.add(rule.code()));
        return checkFormRules(List.copyOf(bound),fields,ctx);
    }

    private List<String> checkFormRules(List<String> codes,Map<String,Object> fields,UserContext ctx) {
        var checked=new ArrayList<String>();
        for (String code:codes) validate(code,fields,ctx,checked);
        return checked;
    }

    private void validate(String code, Map<String,Object> fields, UserContext ctx, List<String> checked) {
        var values=jdbc.queryForList("SELECT spel_expression,violation_message,kb_id FROM rule_definition WHERE rule_code=? AND status='ACTIVE' FOR SHARE",code);
        if (values.isEmpty()) throw new BizException(ErrorCode.RULE_VIOLATION,"规章不可用，请联系管理员");
        var check=spel.testEvaluate(values.get(0).get("spel_expression").toString(),Map.of("form",fields,"incident",fields,"row",fields),ctx);
        if (!(check.get("rawResult") instanceof Boolean)) throw new BizException(ErrorCode.RULE_VIOLATION,"无法完成规章校验");
        if (Boolean.TRUE.equals(check.get("triggered"))) {
            var rule=values.get(0);
            boolean visible=ctx.hasAllScope(ctx.getAllowedKbIds()) || ctx.getAllowedKbIds().contains(rule.get("kb_id"));
            throw new BizException(ErrorCode.RULE_VIOLATION,visible?rule.get("violation_message").toString():"未通过业务规章校验，请联系管理员");
        }
        checked.add(code);
    }

    private String recoveryTime(String value) {
        try { return LocalDateTime.parse(value).toString(); }
        catch (DateTimeParseException ex) { throw new BizException(ErrorCode.BAD_REQUEST,"请填写有效的恢复时间"); }
    }

    private String required(Map<String,String> form,String key) {
        String value=Objects.toString(form.get(key),"").strip();
        if (value.isEmpty() || value.length()>2000) throw new BizException(ErrorCode.BAD_REQUEST,"请补齐必要信息");
        return value;
    }
    private double number(Map<String,String> form,String key) {
        String value=required(form,key);
        if(!value.matches("[0-9]{1,8}([.][0-9]+)?")) throw new BizException(ErrorCode.BAD_REQUEST,"请填写有效的实测值");
        return Double.parseDouble(value);
    }
}
