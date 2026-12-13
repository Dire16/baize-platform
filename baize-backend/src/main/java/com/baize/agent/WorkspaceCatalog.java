package com.baize.agent;

import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.ontology.OntologyKernelService;
import com.baize.security.UserContext;
import com.baize.security.ViewProjectionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/** The same authorized definitions are used for model routing and confirmation. */
@Service
@RequiredArgsConstructor
public class WorkspaceCatalog {
    private final OntologyKernelService ontology;
    private final ViewProjectionService projection;
    private final ObjectMapper json;

    public record Option(String value, String label) {}
    public record Field(String name, String label, String type, boolean required, boolean ask, List<Option> options) {}
    public record Type(String typeCode, String typeName, String sceneDescription, Object aliases,
                       List<String> properties, List<Action> actions) {
        public Action requireAction(String code) {
            return actions.stream().filter(a -> a.actionCode.equals(code)).findFirst()
                    .orElseThrow(() -> new BizException(ErrorCode.PERM_ACTION_DENIED,"该本体没有可用的办理动作，请重新描述需求"));
        }
    }
    public record Action(String actionCode, String actionName, String sceneDescription, Object triggerIntents,
                         boolean dateRange, List<Field> fields, @com.fasterxml.jackson.annotation.JsonIgnore String mode,
                         @com.fasterxml.jackson.annotation.JsonIgnore String connector,
                         @com.fasterxml.jackson.annotation.JsonIgnore List<String> rules,
                         @com.fasterxml.jackson.annotation.JsonIgnore List<String> autoFields) {
        public Action(String code,String name,String scene,Object intents,boolean range,List<Field> fields,
                      String mode,String connector,List<String> rules) {
            this(code,name,scene,intents,range,fields,mode,connector,rules,List.of());
        }
        public boolean specialized() {
            return Set.of("ACTION_DISPATCH_WORKORDER","ACTION_REPAIR_FEEDBACK").contains(actionCode);
        }
    }

    public Map<String,Type> load(UserContext ctx, WorkspaceService.Scope scope) {
        return load(ctx,scope,false);
    }

    @SuppressWarnings("unchecked")
    public Map<String,Type> load(UserContext ctx, WorkspaceService.Scope scope, boolean collection) {
        var catalog = new LinkedHashMap<String,Type>();
        var definitions = ontology.listActionDefinitions();
        for (var row : ontology.listObjectTypes()) {
            String code = row.get("typeCode").toString();
            if ("GENERAL".equals(scope.industryDomain()) && Set.of("Incident","Asset").contains(code)) continue;
            if (!"ACTIVE".equals(row.get("status"))) continue;
            // A newly published collection may have no ledger rows to create a workspace scope yet.
            if (!List.of("GENERAL",scope.industryDomain()).contains(row.get("industryDomain"))
                    && !(collection && "GENERAL".equals(scope.industryDomain())
                    && WorkspaceService.canReadDomain(ctx,Objects.toString(row.get("industryDomain"),"")))) continue;
            var roles = (Map<String,Object>)row.getOrDefault("roleViewConfig",Map.of());
            if (!OntologyKernelService.isObjectTypeVisibleToContext(roles,ctx)) continue;
            var config = json.valueToTree(row.get("adapterConfig"));
            String datasource = "LeaveRequest".equals(code) ? "DS_MOCK_OA" : config.path("datasourceCode").asText("");
            if (!datasource.isBlank() && !ctx.hasAllScope(ctx.getAllowedDatasources()) && !ctx.getAllowedDatasources().contains(datasource)) continue;
            var schema = new LinkedHashMap<String,Object>();
            for (var field : json.valueToTree(row.get("fieldSchema"))) {
                String key = field.path("key").asText("");
                if (!key.isBlank()) schema.put(key,field);
            }
            var visible = projection.projectProperties(schema,roles,ctx);
            var permitted = projection.resolveAuthorizedActions(roles,ctx);
            var actions = new ArrayList<Action>();
            for (var a : definitions) {
                String id = a.get("actionCode").toString();
                if (ctx.isSodReadonly() || !code.equals(a.get("targetObjectType")) || !"ACTIVE".equals(a.get("status"))) continue;
                if (!ctx.hasAllScope(ctx.getAllowedActions()) && !ctx.getAllowedActions().contains(id)) continue;
                if (!roles.isEmpty() && !permitted.contains(id)) continue;
                if (strings(a.get("sodForbiddenRoles")).stream().anyMatch(ctx::hasRole)) continue;
                var form = json.valueToTree(a.get("formSchema"));
                var autoFields=strings(a.get("formSchema") instanceof Map<?,?> map ? map.get("autoFields") : null);
                if (!collection && (form.path("collectionOnly").asBoolean() || !autoFields.isEmpty())) continue;
                if (!Set.of("targetCode","surveyWeek").containsAll(autoFields)) continue;
                if (collection && (!"HOSTED_LEDGER".equals(a.get("adapterMode"))
                        || !form.path("connectorCode").asText("").isBlank()
                        || Set.of("Incident","LeaveRequest","Asset","WorkOrder").contains(code))) continue;
                var fields = fields(form,visible,json);
                var action = new Action(id,a.get("actionName").toString(),Objects.toString(a.get("sceneDescription"),""),
                        a.get("triggerIntents"),form.path("dateRange").asBoolean(),fields,
                        a.get("adapterMode").toString(),form.path("connectorCode").asText(""),strings(a.get("boundRuleCodes")),autoFields);
                if(fields.stream().anyMatch(f->autoFields.contains(f.name()))) continue;
                if (action.specialized() ? "Incident".equals(code) : !fields.isEmpty()) actions.add(action);
            }
            catalog.put(code,new Type(code,row.get("typeName").toString(),Objects.toString(row.get("sceneDescription"),""),
                    row.get("aliases"),List.copyOf(visible.keySet()),actions));
        }
        return catalog;
    }

    private List<String> strings(Object value) {
        return value instanceof List<?> list ? list.stream().map(Object::toString).toList() : List.of();
    }

    public static List<Field> fields(JsonNode form, Map<String,Object> schema,ObjectMapper json) {
        var fields = new ArrayList<Field>();
        var names = new HashSet<String>();
        for (var f : form.path("fields")) {
            String name = f.path("name").asText(f.path("key").asText(""));
            if ("applicantCode".equals(name)) continue; // Always provided by the authenticated session.
            if (!name.matches("[A-Za-z][A-Za-z0-9_]{0,63}") || !names.add(name)
                    || Set.of("constructor","prototype","hasShiftConflict","operatorCode","depotId","ownerId").contains(name)) return List.of();
            JsonNode base = json.valueToTree(schema.get(name));
            var options = new ArrayList<Option>();
            for (var o : f.has("options") ? f.path("options") : f.has("enumValues") ? f.path("enumValues") : base.path("enumValues")) {
                String value = o.path("value").asText(o.asText(""));
                if (!value.isBlank()) options.add(new Option(value,o.path("label").asText(value)));
            }
            String type = f.path("type").asText(base.path("type").asText("text"));
            if (!options.isEmpty()) type="enum";
            else if ("string".equals(type)) type="text";
            else if (!Set.of("text","textarea","number","date","datetime-local","email","tel").contains(type)) return List.of();
            fields.add(new Field(name,f.path("label").asText(base.path("label").asText(name)),type,
                    f.path("required").asBoolean(),f.path("ask").asBoolean(),options));
        }
        return fields;
    }
}
