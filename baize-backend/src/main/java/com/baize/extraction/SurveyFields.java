package com.baize.extraction;

import com.baize.agent.WorkspaceCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.*;
import java.util.regex.Pattern;

import static com.baize.extraction.FormRequirements.invalid;

/** Check the same editable fields the employee will actually receive. */
final class SurveyFields {
    private static final Set<String> AUTOMATIC=Set.of("targetCode","surveyWeek");
    private static final Pattern REF=Pattern.compile("#form\\s*(?:\\.\\s*|\\[\\s*['\"])([A-Za-z][A-Za-z0-9_]*)");

    static void requireRawForm(JsonNode draft,FormRequirements request){
        if(!request.constrained())return;
        JsonNode actions=draft.path("actions");
        if(!actions.isArray() || actions.size()!=1 || actions.get(0).path("actionCode").asText("").isBlank())
            throw invalid("需要一张完整的表单");
        var fields=actions.get(0).path("formSchema").path("fields");
        if(!fields.isArray() || fields.isEmpty())throw invalid("模型没有生成填写项");
    }

    @SuppressWarnings("unchecked")
    static void normalize(Map<String,Object> payload,FormRequirements request,ObjectMapper json){
        for(var action:(List<Map<String,Object>>)payload.get("actions")){
            var schema=(Map<String,Object>)action.get("formSchema");
            boolean collection=request.collection() || Boolean.TRUE.equals(schema.get("collectionOnly")) ||
                    schema.containsKey("autoFields");
            if(!request.constrained() && !collection)continue;
            var automatic=automatic(json.valueToTree(schema));
            var editable=new ArrayList<Map<String,Object>>();
            if(!(schema.get("fields") instanceof List<?> fields))throw invalid("填写项格式错误");
            for(var raw:fields){
                if(!(raw instanceof Map<?,?> field))throw invalid("填写项格式错误");
                String name=Objects.toString(field.get("name")!=null?field.get("name"):field.get("key"),"");
                String label=Objects.toString(field.get("label"),"").strip();
                if(automatic.contains(name)){
                    if(request.labels().contains(label))throw invalid("指定的填写项不能改为系统生成");
                    continue;
                }
                var copy=new LinkedHashMap<>((Map<String,Object>)field);
                copy.put("label",label);
                if(request.textBox() && Set.of("string","text","textarea").contains(Objects.toString(field.get("type"),"text"))){
                    if(request.singleLine())copy.put("type","text");
                    else if(request.count()==1)copy.put("type","textarea");
                }
                editable.add(copy);
            }
            // Never guess by position. A complete explicit list allows unambiguous selection and ordering.
            if(!request.labels().isEmpty()){
                var ordered=new ArrayList<Map<String,Object>>();
                for(String label:request.labels()){
                    var matches=editable.stream().filter(f->label.equals(f.get("label"))).toList();
                    if(matches.size()!=1)throw invalid("缺少或重复指定的填写项「"+label+"」");
                    ordered.add(matches.get(0));
                }
                editable=ordered;
            }
            schema.put("fields",editable);
            if(collection){
                schema.put("collectionOnly",true);
                action.put("sceneDescription","员工填写 "+editable.size()+" 项。"+
                        (automatic.contains("targetCode")?"系统生成下发批次编号。":"")+
                        (automatic.contains("surveyWeek")?"系统按下发时间计算周次。":""));
            }
        }
        verify(json.valueToTree(payload),request,json);
    }

    private static Set<String> automatic(JsonNode schema){
        var keys=new LinkedHashSet<String>();
        if(schema.has("autoFields") && !schema.get("autoFields").isArray())throw invalid("自动填写配置错误");
        for(var key:schema.path("autoFields")){
            if(!AUTOMATIC.contains(key.asText()))throw invalid("表单包含系统无法自动填写的字段");
            keys.add(key.asText());
        }
        return keys;
    }

    static void verify(JsonNode draft,FormRequirements request,ObjectMapper json){
        requireRawForm(draft,request);
        for(var action:draft.path("actions")){
            var schema=action.path("formSchema");
            boolean collection=schema.path("collectionOnly").asBoolean();
            if(!request.constrained() && !collection && !schema.has("autoFields"))continue;
            if((request.collection() || schema.has("autoFields")) && !collection)
                throw invalid("填报表单缺少下发配置");
            if(collection && (!"HOSTED_LEDGER".equals(action.path("adapterMode").asText()) ||
                    !schema.path("connectorCode").asText().isBlank()))throw invalid("该表单配置不支持下发");
            var fields=WorkspaceCatalog.fields(schema,Map.of(),json);
            if(fields.isEmpty() || fields.size()!=schema.path("fields").size())
                throw invalid("表单包含无法展示或重复的填写项");
            if(request.count()>0 && fields.size()!=request.count())
                throw invalid("要求填写 "+request.count()+" 项，实际生成 "+fields.size()+" 项");
            var labels=fields.stream().map(WorkspaceCatalog.Field::label).toList();
            if(labels.stream().anyMatch(String::isBlank) || new HashSet<>(labels).size()!=labels.size())
                throw invalid("题目为空或重复");
            if(!request.labels().isEmpty() && !request.labels().equals(labels))throw invalid("题目名称或顺序与原要求不符");
            var allowed=automatic(schema);
            for(var field:fields){
                if(!allowed.add(field.name()))throw invalid("系统生成项与员工填写项重复");
                if(request.singleLine() && !"text".equals(field.type()))throw invalid("要求单行输入框");
                if(request.textBox() && !Set.of("text","textarea","tel","email","number","date","datetime-local").contains(field.type()))
                    throw invalid("要求文本框，实际生成了其他控件");
            }
            var rule=draft.path("rule");
            if(!action.path("actionCode").asText().equals(rule.path("boundActionCode").asText()))continue;
            String expr=rule.path("spelExpression").asText();
            if(expr.contains("#incident") || expr.contains("#row"))throw invalid("表单规则引用了无关业务数据");
            var refs=REF.matcher(expr);
            while(refs.find())if(!allowed.contains(refs.group(1)))throw invalid("表单规则引用了不存在的字段 "+refs.group(1));
        }
    }
}
