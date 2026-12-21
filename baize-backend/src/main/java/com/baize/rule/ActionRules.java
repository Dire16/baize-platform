package com.baize.rule;

import com.baize.adapter.OntoObjectRecord;
import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;
import java.nio.charset.StandardCharsets;

/** Resolve the effective hard limits once per decision; reload and lock them at commit time. */
@Service
@RequiredArgsConstructor
public class ActionRules {
    private final JdbcTemplate db;
    private final SpelRuleEngine engine;

    private static final Pattern REFERENCE = Pattern.compile(
            "#(?:form|row|incident|user)(?:\\.|\\[['\"])([\\p{L}_][\\p{L}\\d_]*)");
    private static final Set<String> VEHICLE = Set.of("backupVehicleSoc","backupAssetCode");
    private static final Set<String> MEASUREMENTS = Set.of("busVoltageV","insulationMohm");
    private static final Set<String> DISPATCH_INPUT = Set.of("priority","assigneeCode","notifySafety","estimatedRecoveryTime");

    public record Rule(String code, int version, String expression, String message, String kb) {
        public boolean visible(UserContext ctx) {
            return ctx.hasAllScope(ctx.getAllowedKbIds()) || ctx.getAllowedKbIds().contains(kb);
        }
        Set<String> fields() {
            var names=new HashSet<String>();
            var matcher=REFERENCE.matcher(expression);
            while(matcher.find()) names.add(matcher.group(1));
            return names;
        }
    }

    public static String fingerprint(List<Rule> rules) {
        // An opaque comparison key avoids exposing rule text from a restricted knowledge base.
        return UUID.nameUUIDFromBytes(rules.toString().getBytes(StandardCharsets.UTF_8)).toString();
    }

    public List<Rule> load(String action,String type,String domain,boolean locking) {
        String sql="""
            SELECT rule_code,rule_version,spel_expression,violation_message,kb_id
            FROM rule_definition r WHERE (bound_action_code=? OR EXISTS (
                SELECT 1 FROM action_definition a WHERE a.action_code=?
                AND jsonb_exists(a.bound_rule_codes,r.rule_code) AND NULLIF(r.bound_action_code,'') IS NULL))
              AND status='ACTIVE' AND enforcement_level='HARD_BLOCK'
              AND industry_domain IN (?, 'GENERAL') AND (target_object_type=? OR target_object_type IS NULL)
            ORDER BY industry_domain='GENERAL', rule_code
            """;
        return db.query(sql+(locking?" FOR SHARE":""),(rs,i)->new Rule(rs.getString(1),rs.getInt(2),
                rs.getString(3),rs.getString(4),rs.getString(5)),action,action,domain,type);
    }

    public static double soc(String value) {
        String raw=Objects.toString(value,"").replaceFirst("%$","").strip();
        if (!raw.matches("[0-9]{1,3}([.][0-9]+)?") || Double.parseDouble(raw)>100)
            throw new BizException(ErrorCode.RULE_VIOLATION,"备用车电量待核对");
        return Double.parseDouble(raw);
    }

    public Map<String,Integer> enforce(List<Rule> rules, OntoObjectRecord event, Map<String,Object> inputs,
                                       UserContext ctx) {
        return evaluate(rules,event,inputs,ctx,false);
    }

    public void previewVehicle(List<Rule> rules,OntoObjectRecord event,Map<String,Object> inputs,UserContext ctx) {
        evaluate(rules,event,inputs,ctx,true);
    }

    private Map<String,Integer> evaluate(List<Rule> rules,OntoObjectRecord event,Map<String,Object> inputs,
                                         UserContext ctx,boolean preview) {
        var facts=new LinkedHashMap<>(event.getProperties());
        facts.put("severity",event.getSeverity());
        facts.put("status",event.getStatus());
        // Optional operational data absent in the original dispatch form.
        facts.putIfAbsent("waterDepthCm",null);
        facts.putIfAbsent("estimatedCost",null);
        // Older demo databases contain a general rule guarded by #incident.pressureMpa != null.
        // A missing map key throws before that guard can run. Preserve any supplied reading.
        if (Boolean.TRUE.equals(facts.get("demo")) && "TRANSIT".equals(event.getIndustryDomain())) {
            facts.putIfAbsent("pressureMpa",null);
        }
        var form=new LinkedHashMap<>(facts);
        form.putAll(inputs);
        // Do not use a stale asset reading on a plan that does not reserve a vehicle.
        if(!inputs.containsKey("backupVehicleSoc")) form.put("backupVehicleSoc",null);
        Map<String,Integer> checked=new LinkedHashMap<>();
        boolean standby="PLAN_A".equals(inputs.get("planId"));
        boolean closing=Boolean.TRUE.equals(inputs.get("close"));
        if(!closing) MEASUREMENTS.forEach(key->form.put(key,null));
        if(!standby) VEHICLE.forEach(key->form.put(key,null));
        var configured=new HashSet<String>();
        for(var rule:rules) {
            String expr=rule.expression();
            var fields=rule.fields();
            configured.addAll(fields);
            // A mixed expression may also protect another branch, e.g. an incident-level condition.
            if(!fields.isEmpty() && ((!standby && VEHICLE.containsAll(fields))
                    || (!closing && MEASUREMENTS.containsAll(fields)))) continue;
            if(preview && !Collections.disjoint(fields,DISPATCH_INPUT)) continue;
            var test=engine.testEvaluate(expr,Map.of("form",form,"incident",facts,"row",form),ctx);
            if(!(test.get("rawResult") instanceof Boolean))
                throw new BizException(ErrorCode.RULE_VIOLATION,rule.visible(ctx)?"规章 "+rule.code()+" 缺少字段或类型不匹配，请核对后重试":"规章校验失败，请联系管理员");
            if(Boolean.TRUE.equals(test.get("triggered"))) {
                throw new BizException(ErrorCode.RULE_VIOLATION,rule.visible(ctx)?rule.message():"未通过业务规章校验，请联系管理员");
            }
            checked.put(rule.code(),rule.version());
        }
        if((standby && !configured.contains("backupVehicleSoc"))
                || (closing && "TRANSIT".equals(event.getIndustryDomain()) && !configured.containsAll(MEASUREMENTS)))
            throw new BizException(ErrorCode.RULE_VIOLATION,"缺少有效的必检规章，请先核对当前行业和动作的规则绑定");
        return checked;
    }
}
