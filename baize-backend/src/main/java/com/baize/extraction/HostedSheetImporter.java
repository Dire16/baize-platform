package com.baize.extraction;

import com.baize.common.BizException;
import com.baize.common.ErrorCode;
import com.baize.ontology.OntologyKernelService;
import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.*;

/** Sheet boundaries and source values come from the stored draft. Only mappings are editable. */
record HostedSheetImporter(JdbcTemplate db, ObjectMapper json, OntologyKernelService ontology) {
    private BizException invalid(String message) { return new BizException(ErrorCode.BAD_REQUEST,message); }

    int publish(Map<String,Object> payload, Map<String,Object> selection, Set<String> published,
                String domain, UserContext ctx) {
        JsonNode rows=json.valueToTree(payload.get("hostedInstances"));
        JsonNode sheets=json.valueToTree(payload.get("hostedSheets"));
        if (!sheets.isArray() || sheets.isEmpty()) {
            if (rows.size()>=50) throw invalid("旧版台账可能已截断，请重新上传原文件后再导入");
            sheets=json.valueToTree(List.of(Map.of("name","历史台账","offset",0,"count",rows.size())));
        }
        var plans=json.valueToTree(selection).path("sheetBindings");
        if (!plans.isArray() || plans.size()!=sheets.size()) throw invalid("请为每张工作表选择目标本体和字段");
        Map<String,String> departments=new LinkedHashMap<>();
        db.query("SELECT dept_code,dept_name FROM sys_department WHERE status='ACTIVE'",rs->{
            String id=rs.getString(1);
            if(ctx.hasAllScope(ctx.getAllowedDepotIds()) || ctx.getAllowedDepotIds().contains(id))
                departments.put(id,rs.getString(2));
        });
        int index=0;
        for(int n=0;n<sheets.size();n++){
            var sheet=sheets.get(n);
            var plan=plans.get(n);
            String name=sheet.path("name").asText();
            String type=plan.path("typeCode").asText();
            if (!published.contains(type) || Set.of("Incident","Asset","WorkOrder","LeaveRequest").contains(type))
                throw invalid(name+" 请绑定本次勾选的独立轻托管本体，不能直接写入系统业务对象");
            var schema=db.queryForList("""
                SELECT field_schema::text FROM onto_object_type WHERE type_code=? AND status='ACTIVE'
                    AND industry_domain IN (?, 'GENERAL') AND adapter_mode='HOSTED_LEDGER'
                """,String.class,type,domain);
            if(schema.isEmpty()) throw invalid(name+" 目标本体未启用、行业域不匹配或非轻托管");
            JsonNode fields;
            try { fields=json.readTree(schema.get(0)); }
            catch(Exception e){ throw invalid(name+" 目标字段定义无效"); }
            var mapping=plan.path("columns");
            var used=new HashSet<String>();
            var keys=new LinkedHashMap<String,JsonNode>();
            for(var f:fields){
                String key=f.path("key").asText(f.path("name").asText());
                String col=mapping.path(key).asText();
                if(col.isBlank()){
                    if(f.path("required").asBoolean()) throw invalid(name+" 缺少必填字段映射 "+key);
                    continue;
                }
                if(key.isBlank() || !used.add(col) || keys.put(key,f)!=null)
                    throw invalid(name+" 字段或来源列重复 "+col);
            }
            if(keys.isEmpty() || keys.size()!=mapping.size()) throw invalid(name+" 请核对勾选字段及对应列");
            if(sheet.path("offset").asInt(-1)!=index) throw invalid("源数据范围不一致，请重新上传");
            int end=index+sheet.path("count").asInt();
            for(; index<end;index++){
                var row=rows.path(index);
                String at=name+" 第 "+(index-sheet.path("offset").asInt()+1)+" 条有效记录";
                String depot=plan.path("depotId").asText("").strip();
                if(depot.isEmpty()) {
                    depot=row.path("depotId").asText("").strip();
                    String label=row.path("所属场站").asText("").strip();
                    if(depot.isEmpty() && !label.isEmpty()){
                        var ids=departments.entrySet().stream().filter(e->label.equals(e.getValue())).map(Map.Entry::getKey).toList();
                        if(ids.size()==1) depot=ids.get(0);
                    }
                    if(!label.isBlank() && !label.equals(departments.get(depot)))
                        throw invalid(at+" 场站名称与组织字典不一致，请明确选择目标场站");
                }
                if(!departments.containsKey(depot)) throw invalid(at+" 场站未匹配、停用或超出权限，请选择有效场站");
                Map<String,Object> props=new LinkedHashMap<>();
                for(var field:keys.entrySet()){
                    String key=field.getKey(),col=mapping.path(key).asText();
                    if(!row.has(col)) throw invalid(at+" 缺少来源列 "+col);
                    String value=row.path(col).asText("").strip();
                    var f=field.getValue();
                    if(value.isEmpty() && f.path("required").asBoolean()) throw invalid(at+" 必填列为空 "+col);
                    if(value.isEmpty()) continue;
                    try{
                        Object converted=switch(f.path("type").asText().toLowerCase(Locale.ROOT)){
                            case "number","decimal","double","float" -> new BigDecimal(value);
                            case "int","integer","long" -> Long.parseLong(value);
                            case "boolean" -> switch(value.toLowerCase(Locale.ROOT)){
                                case "true","1","是" -> true;
                                case "false","0","否" -> false;
                                default -> throw invalid(at+" 布尔列有误 "+col);
                            };
                            case "date" -> java.time.LocalDate.parse(value).toString();
                            default -> value;
                        };
                        props.put(key,converted);
                    }catch(NumberFormatException | java.time.DateTimeException e){throw invalid(at+" 列格式有误 "+col);}
                }
                if(props.isEmpty()) throw invalid(at+" 未映射到有效值");
                String title=props.values().iterator().next().toString();
                if(title.length()>200) title=title.substring(0,200);
                ontology.createInstance(Map.of("objectTypeCode",type,"industryDomain",domain,
                        "instanceCode","IMP-"+UUID.randomUUID(),"title",title,"status","OPEN",
                        "depotId",depot,"depotName",departments.get(depot),"properties",props),ctx);
            }
        }
        if(index!=rows.size()) throw invalid("工作表行数与有效行数不一致，已取消本次发布");
        return index;
    }
}
