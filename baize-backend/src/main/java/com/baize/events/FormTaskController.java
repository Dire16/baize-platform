package com.baize.events;

import com.baize.action.WorkspaceActionService;
import com.baize.agent.WorkspaceForm;
import com.baize.audit.AuditLogService;
import com.baize.common.*;
import com.baize.events.FormDistributionService.Template;
import com.baize.security.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/events/forms")
@RequiredArgsConstructor
public class FormTaskController {
    private final FormDistributionService service;
    private final WorkspaceActionService actions;
    private final FourDimPermissionGuard guard;
    private final AuditLogService audit;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    private UserContext viewer(){
        var ctx=UserContextHolder.require();
        guard.assertMenuAccess(ctx,"events");
        return ctx;
    }

    @PostMapping("/preview")
    public ApiResponse<?> preview(@RequestBody FormDistributionService.Selection req){
        return ApiResponse.ok(service.preview(viewer(),req));
    }

    @PostMapping("/send")
    public ApiResponse<?> send(@RequestBody FormDistributionService.Send req){
        return ApiResponse.ok(Map.of("sent",true,"batchId",service.send(viewer(),req)));
    }

    private record Task(Template template,String answers,boolean writable,Map<String,String> automatic) {}

    private Task task(UserContext ctx,String code,boolean requireWritable){
        var rows=db.queryForList("""
                SELECT b.form_snapshot::text AS template,t.form_answers::text AS answers,
                       b.batch_id::text AS "targetCode",
                       to_char(b.created_at AT TIME ZONE 'Asia/Shanghai','IYYY-"W"IW') AS "surveyWeek",
                       (t.recipient_code=? AND t.completed_at IS NULL) AS writable
                FROM collaboration_task t JOIN form_distribution b ON b.batch_id=t.form_batch
                WHERE t.task_code=? AND (t.recipient_code=? OR t.sender_code=?)
                """,ctx.getUserCode(),code,ctx.getUserCode(),ctx.getUserCode());
        if(rows.isEmpty())throw new BizException(ErrorCode.NOT_FOUND,"未找到填报待办");
        var row=rows.get(0);
        boolean writable=Boolean.TRUE.equals(row.get("writable"));
        if(requireWritable&&!writable)throw new BizException(ErrorCode.CONFLICT,"仅收件人可填写未提交的表单");
        try{
            var template=json.readValue(row.get("template").toString(),Template.class);
            var automatic=new LinkedHashMap<String,String>();
            for(String key:template.autoFields()){
                if(Set.of("targetCode","surveyWeek").contains(key)) automatic.put(key,row.get(key).toString());
            }
            return new Task(template,(String)row.get("answers"),writable,automatic);
        }catch(JsonProcessingException ex){throw new BizException(ErrorCode.INTERNAL_ERROR,"无法读取表单");}
    }

    @GetMapping("/{code}")
    public ApiResponse<?> detail(@PathVariable String code) throws JsonProcessingException {
        var task=task(viewer(),code,false);
        var answers=task.answers==null?json.createObjectNode():json.readTree(task.answers);
        var info=new LinkedHashMap<>(task.automatic);
        info.replaceAll((key,value)->answers.path(key).asText(value));
        return ApiResponse.ok(Map.of("fields",task.template.fields(),"writable",task.writable,
                "automatic",info,"values",answers));
    }

    public record Prefill(String text,String model,String reasoningEffort) {}

    @PostMapping("/{code}/prefill")
    public ApiResponse<?> prefill(@PathVariable String code,@RequestBody Prefill req){
        var template=task(viewer(),code,true).template;
        String text=Objects.toString(req.text(),"").strip();
        if(text.isBlank()||text.length()>4000)throw new BizException(ErrorCode.BAD_REQUEST,"请输入 1 至 4000 字填报内容");
        var route=service.ask(req.model(),req.reasoningEffort(),"""
                从员工本次自述里提取表单值，只返回 JSON {"values":{"字段name":"原文片段"}}。
                字段值必须逐字摘录，包含日期和枚举的中文原文，不要格式化、补全或推测，未提到的字段省略。
                """,Map.of("fields",template.fields(),"text",text));
        var suggestion=WorkspaceForm.suggest("Collection",template.action(),null,text,route,WorkspaceForm.today());
        return ApiResponse.ok(suggestion.pending().values());
    }

    @Transactional
    @PostMapping("/{code}/submit")
    public ApiResponse<?> submit(@PathVariable String code,@RequestBody Map<String,String> values){
        var ctx=viewer();
        var task=task(ctx,code,true);
        var template=task.template;
        var answers=WorkspaceForm.validate(template.action(),values);
        if(answers.isEmpty())throw new BizException(ErrorCode.BAD_REQUEST,"请至少填写一项");
        answers.putAll(task.automatic);
        var rules=actions.checkCollectionRules(template.actionCode(),template.rules(),answers,ctx);
        int changed=db.update("""
                UPDATE collaboration_task SET form_answers=?::jsonb,started_at=NOW(),completed_at=NOW(),result='已提交填报'
                WHERE task_code=? AND form_batch IS NOT NULL AND recipient_code=? AND completed_at IS NULL
                """,json.valueToTree(answers).toString(),code,ctx.getUserCode());
        if(changed!=1)throw new BizException(ErrorCode.CONFLICT,"表单已提交，请刷新待办");
        audit.recordAllowed(ctx,"FORM_SUBMIT","TASK:"+code,"提交填报表单",rules,Map.of("actionCode",template.actionCode()));
        return ApiResponse.ok(Map.of("submitted",true));
    }
}
