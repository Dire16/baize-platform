package com.baize.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.charset.StandardCharsets;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={"baize.llm.enabled=false","baize.security.demo-quick-switch-enabled=true"})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="BAIZE_ISOLATED_TEST", matches="true")
class WorkspaceIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ConfigurableEnvironment environment;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @SpyBean OpenAiCompatibleLlmClient llm;
    private String token;
    private static final String WEST = "DEPOT_WEST/TRANSIT";

    private JsonNode call(MockHttpServletRequestBuilder req,int expected) throws Exception {
        if (token!=null) req.header("Authorization","Bearer "+token);
        var result=mvc.perform(req).andExpect(status().is(expected)).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray());
    }
    private void login(String user) throws Exception {
        token=null;
        token=call(post("/api/auth/switch-role").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("userCode",user))),200).at("/data/token").asText();
    }
    private JsonNode submit(String action,String code,String key,Map<String,String> fields,int expected) throws Exception {
        return call(post("/api/actions/verify-execute").contentType("application/json").content(json.writeValueAsBytes(
                Map.of("scopeId",WEST,"instanceCode",code,"actionCode",action,"requestId",key,"formData",fields))),expected);
    }
    private JsonNode detail(String code,int status) throws Exception {
        return call(get("/api/workspace/detail").param("scopeId",WEST).param("instanceCode",code),status).path("data");
    }

    private JsonNode decide(Map<String,?> request) throws Exception {
        String stream=mvc.perform(post("/api/workspace/decision").header("Authorization","Bearer "+token)
                .contentType("application/json").content(json.writeValueAsBytes(request))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(stream.lines().reduce((first,last)->last).orElseThrow());
    }

    @Test @Transactional void historySurvivesLoginAndStaysPrivate() throws Exception {
        String root="/api/workspace/history";
        String chat=root+"/chats/"+java.util.UUID.randomUUID();
        String turn=chat+"/turns/"+java.util.UUID.randomUUID();
        login("EMP_ZHANG");
        var project=call(post(root+"/projects").param("scopeId",WEST).contentType("application/json")
                .content("{\"name\":\"排班\"}"),200).at("/data/id").asText();
        String body=json.writeValueAsString(Map.of("name","早班","projectId",project,
                "turn",Map.of("question","明天的安排","text","请查排班表","action","ignored")));
        for(int i=0;i<2;i++) call(put(turn).param("scopeId",WEST).contentType("application/json").content(body),200);
        login("EMP_LI");
        assertThat(call(get(root).param("scopeId",WEST),200).toString()).doesNotContain(project);
        call(get(chat).param("scopeId",WEST),404);
        call(put(turn).param("scopeId",WEST).contentType("application/json").content(body),404);
        call(delete(root+"/projects/"+project).param("scopeId",WEST),404);
        login("EMP_ZHANG");
        var data=call(get(chat).param("scopeId",WEST),200).path("data");
        assertThat(data).hasSize(1);
        assertThat(data.at("/0/text").asText()).isEqualTo("请查排班表");
        assertThat(data.get(0).has("action")).isFalse();
        call(put(chat).param("scopeId",WEST).contentType("application/json").content("{\"name\":\"早班安排\"}"),200);
        assertThat(call(get(root).param("scopeId",WEST),200).at("/data/chats/0/projectId").asText("")).isEmpty();
        call(put(chat).param("scopeId",WEST).contentType("application/json").content(body),200);
        call(delete(root+"/projects/"+project).param("scopeId",WEST),200);
        assertThat(call(get(root).param("scopeId",WEST),200).at("/data/chats/0/projectId").asText("")).isEmpty();
        assertThat(call(get(chat).param("scopeId",WEST),200).path("data")).hasSize(1);
    }

    @Test @Transactional void messageRequestOnlyPreparesDraft() throws Exception {
        login("EMP_ZHANG");
        var count=jdbc.queryForObject("SELECT count(*) FROM collaboration_task",Long.class);
        var draft=decide(Map.of("scopeId",WEST,"question","帮我给李师傅发条消息，明天九点开会")).path("data");
        assertThat(draft.at("/meta/tool").asText()).isEqualTo("MESSAGE");
        assertThat(draft.path("recipient").asText()).isEqualTo("李师傅");
        assertThat(draft.path("content").asText()).isEqualTo("明天九点开会");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM collaboration_task",Long.class)).isEqualTo(count);
    }

    @Test void aChoiceResolvesTheSameSymptomToEitherManualOrWorkOrder() throws Exception {
        login("EMP_WANG");
        var target=new ModelRegistry.Target("https://example.test","test","local","local","","p");
        doReturn(target).when(llm).resolve(anyString());
        doAnswer(invocation->{
            String prompt=invocation.getArgument(1);
            String answer=prompt.contains("\"facts\":")
                    ? "{\"reply\":\"已查到相关资料\"}"
                    : "{\"tool\":\"QUERY\",\"typeCode\":\"Incident\",\"query\":\"空调压缩机异响\"}";
            return new OpenAiCompatibleLlmClient.LlmResponse(true,"local",answer,"",10,1,null);
        }).when(llm).chatForDecision(eq(target),anyString());
        String symptom="空调压缩机异响";
        var first=decide(Map.of("scopeId",WEST,"question",symptom)).path("data");
        assertThat(first.at("/meta/tool").asText()).isEqualTo("CLARIFY");
        assertThat(first.path("choices")).hasSize(2);
        assertThat(first.toString()).doesNotContain("INC-WEST-2026-002","HVAC-COMP-02");
        var manual=decide(Map.of("scopeId",WEST,"question",symptom,"intent",first.at("/choices/0/intent"))).path("data");
        assertThat(manual.at("/documents/0/title").asText()).contains("空调压缩机异响");
        assertThat(manual.has("entry")).isFalse();
        var workOrder=decide(Map.of("scopeId",WEST,"question",symptom,"intent",first.at("/choices/1/intent"))).path("data");
        assertThat(workOrder.at("/entry/graph/center/instanceCode").asText()).isEqualTo("INC-WEST-2026-002");
        assertThat(workOrder.path("action").asText()).isEmpty();
        assertThat(workOrder.has("documents")).isFalse();
    }

    @Test void troubleshootingRetrievesTheSeededManualOnlyForAuthorizedUsers() throws Exception {
        String title="电动客车空调压缩机异响与制冷衰减阶梯排查手册";
        var target=new ModelRegistry.Target("https://example.test","test","local","local","","p");
        doReturn(target).when(llm).resolve(anyString());
        doAnswer(invocation->{
            String prompt=invocation.getArgument(1);
            String answer=prompt.contains(title)
                    ? "{\"reply\":\"请参阅检修手册。\"}"
                    : "{\"tool\":\"QUERY\",\"typeCode\":\"Incident\",\"query\":\"空调压缩机异响\"}";
            return new OpenAiCompatibleLlmClient.LlmResponse(true,"local",answer,"",10,1,null);
        }).when(llm).chatForDecision(eq(target),anyString());
        var body=json.writeValueAsBytes(Map.of("scopeId",WEST,"question","空调压缩机异响怎么排查"));
        for (String user:java.util.List.of("EMP_LI","EMP_ZHANG")) {
            login(user);
            String stream=mvc.perform(post("/api/workspace/decision").header("Authorization","Bearer "+token)
                    .contentType("application/json").content(body)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            var result=json.readTree(stream.lines().reduce((first,last)->last).orElseThrow()).path("data");
            assertThat(result.at("/meta/tool").asText()).isEqualTo("KNOWLEDGE");
            assertThat(result.path("action").asText()).isEmpty();
            if("EMP_LI".equals(user)){
                assertThat(result.at("/documents/0/title").asText()).isEqualTo(title);
                assertThat(result.at("/documents/0/excerpt").asText()).contains("HVAC-COMP-02");
            } else {
                assertThat(stream).doesNotContain(title,"HVAC-COMP-02");
                assertThat(result.path("reply").asText()).contains("未检索到");
            }
        }
    }

    private JsonNode formPost(String path,Map<String,?> body,int status) throws Exception {
        return call(post("/api/events/forms/"+path).contentType("application/json")
                .content(json.writeValueAsBytes(body)),status).path("data");
    }

    @Autowired com.baize.ontology.OntologyKernelService kernel;
    @Autowired com.baize.security.UserOrgRepository users;
    @Autowired com.baize.extraction.ExtractionService extraction;

    private OpenAiCompatibleLlmClient.LlmResponse generatedForm(String fields) {
        String content="""
            {"objectTypes":[{"typeCode":"LessonReview","typeName":"课程建议"}],
             "actions":[{"actionCode":"ACTION_REVIEW_LESSON","actionName":"课程建议问卷",
             "formSchema":{"fields":[%s]}}],"rule":{"ruleCode":"RULE-LESSON-TEST","spelExpression":"false"}}
            """.formatted(fields);
        return new OpenAiCompatibleLlmClient.LlmResponse(true,"local",content,"",12,1,null);
    }

    @Test @Transactional void streamedExtractionRetriesAndKeepsTheOriginalRequestOnEdit() throws Exception {
        login("EMP_ZHAO");
        var admin=users.findByUserCode("EMP_ZHAO").orElseThrow();
        var wrong=generatedForm("""
                {"name":"rating","label":"评分"},{"name":"remarks","label":"备注"}
                """);
        var right=generatedForm("""
                {"name":"idea","label":"建议改进哪一课？","type":"string","required":true}
                """);
        doReturn(new ModelRegistry.Target("https://example.test","test","local","local","","p")).when(llm).resolve(anyString());
        doReturn(wrong).when(llm).chatForExtractionStream(anyString(),anyString(),anyString(),any(),any());
        doReturn(right).when(llm).chatForExtraction(anyString(),anyString(),contains("建议改进哪一课？"));
        var events=new java.util.ArrayList<JsonNode>();
        var draft=extraction.extractFourInOneDraftStream(Map.of("industryDomain","GENERAL",
                "freeText","课程建议问卷只要一个框，问题是“建议改进哪一课？”"),admin,
                (type,data)->events.add(json.valueToTree(data)));
        assertThat(events.stream().filter(e->e.path("retry").asBoolean()).count()).isOne();
        assertThat(draft.get("totalTokens")).isEqualTo(24);
        String id=draft.get("draftCode").toString();
        var original=json.valueToTree(draft.get("draftPayload"));
        assertThat(original.at("/actions/0/formSchema/fields/0/label").asText()).isEqualTo("建议改进哪一课？");
        var edited=(com.fasterxml.jackson.databind.node.ObjectNode)original.deepCopy();
        edited.remove("_extractMeta");
        ((com.fasterxml.jackson.databind.node.ArrayNode)edited.at("/actions/0/formSchema/fields"))
                .addObject().put("name","phone").put("label","电话");
        org.assertj.core.api.Assertions.assertThatThrownBy(()->extraction.updateDraft(id,Map.of("draftPayload",edited),admin))
                .isInstanceOf(com.baize.common.BizException.class);
    }

    @Test @Transactional void modelOutageCannotReplaceAnExplicitFormWithAnIndustryExample() {
        var admin=users.findByUserCode("EMP_ZHAO").orElseThrow();
        doReturn(OpenAiCompatibleLlmClient.LlmResponse.unavailable("offline")).when(llm)
                .chatForExtraction(anyString(),anyString(),anyString());
        org.assertj.core.api.Assertions.assertThatThrownBy(()->extraction.extractFourInOneDraft(
                Map.of("draftTitle","培训问卷","audioText","请只留一个输入框"),admin))
                .isInstanceOf(com.baize.common.BizException.class).hasMessageContaining("未保存草稿");
    }

    @Test @Transactional void checkedQuestionsReachEmployeesUnchanged() throws Exception {
        login("EMP_ZHAO");
        var admin=users.findByUserCode("EMP_ZHAO").orElseThrow();
        var form=generatedForm("""
                {"name":"idea","label":"意见和建议","type":"string","required":true}
                """);
        doReturn(form).when(llm).chatForExtraction(anyString(),anyString(),anyString());
        var draft=extraction.extractFourInOneDraft(Map.of("industryDomain","GENERAL",
                "freeText","课程建议问卷只要一个框，输入意见和建议"),admin);
        String id=draft.get("draftCode").toString();
        extraction.updateDraft(id,Map.of("draftPayload",draft.get("draftPayload")),admin);
        extraction.publishDraft(id,Map.of("includeSimulation",false),admin);
        String scope="GROUP_IT/GENERAL";
        var preview=formPost("preview",Map.of("scopeId",scope,"actionCode","ACTION_REVIEW_LESSON","orgCode","DEPOT_WEST"),200);
        assertThat(preview.path("fields")).hasSize(1);
        var send=Map.of("requestId",java.util.UUID.randomUUID().toString(),"scopeId",scope,
                "actionCode","ACTION_REVIEW_LESSON","orgCode","DEPOT_WEST","fingerprint",preview.path("fingerprint").asText());
        String batch=formPost("send",send,200).path("batchId").asText();
        login("EMP_LI");
        String code=jdbc.queryForObject("SELECT task_code FROM collaboration_task WHERE form_batch=?::uuid AND recipient_code='EMP_LI'",String.class,batch);
        var detail=call(get("/api/events/forms/"+code),200).path("data");
        assertThat(detail.path("fields")).hasSize(1);
        assertThat(detail.at("/fields/0/label").asText()).isEqualTo("意见和建议");
        assertThat(detail.at("/fields/0/type").asText()).isEqualTo("textarea");
        formPost(code+"/submit",Map.of("idea","建议增加实操环节"),200);
    }

    @Test @Transactional void persistentMismatchNeverSavesFallbackOrBadDraft() {
        var admin=users.findByUserCode("EMP_ZHAO").orElseThrow();
        var before=jdbc.queryForObject("SELECT count(*) FROM extraction_draft",Integer.class);
        doReturn(generatedForm("")).when(llm).chatForExtraction(anyString(),anyString(),anyString());
        org.assertj.core.api.Assertions.assertThatThrownBy(()->extraction.extractFourInOneDraft(
                Map.of("freeText","请设计三个字段"),admin)).isInstanceOf(com.baize.common.BizException.class);
        verify(llm,times(2)).chatForExtraction(anyString(),anyString(),anyString());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM extraction_draft",Integer.class)).isEqualTo(before);
    }

    @Test @Transactional void distributedTemplateKeepsItsPublishedFields() throws Exception {
        var admin=users.findByUserCode("EMP_ZHAO").orElseThrow();
        login("EMP_ZHAO");
        kernel.upsertObjectType(Map.of("typeCode","TrainingInterest","typeName","培训意向","industryDomain","TRANSIT"),admin);
        var action="ACTION_TRAINING_SURVEY";
        var form=Map.of("fields",java.util.List.of(Map.of("name","topic","label","培训主题","required",true)));
        kernel.upsertActionDefinition(action,Map.of("actionName","培训意向表","targetObjectType","TrainingInterest","formSchema",form),admin);
        String scope="GROUP_IT/GENERAL";
        var draft=formPost("preview",Map.of("scopeId",scope,"question","把培训意向表发给公交城西场站"),200);
        assertThat(draft.path("actionCode").asText()).isEqualTo(action);
        var request=Map.of("scopeId",scope,"requestId",java.util.UUID.randomUUID().toString(),
                "actionCode",action,"orgCode","DEPOT_WEST","fingerprint",draft.path("fingerprint").asText());
        formPost("send",request,200);
        kernel.upsertActionDefinition(action,Map.of("actionName","新版培训表","targetObjectType","TrainingInterest",
                "formSchema",Map.of("fields",java.util.List.of(Map.of("name","other")))),admin);
        formPost("send",request,409);
        String path=testDraft("EMP_ZHAO",Map.of("rule",Map.of("ruleCode","RULE-P0-TRAINING",
                "ruleName","培训内容验收","spelExpression","#form.topic == '待定'","boundActionCode",action)));
        publish(path,Map.of("includeRule",true),200);
        login("EMP_ZHANG");
        String code=jdbc.queryForObject("SELECT task_code FROM collaboration_task WHERE content='培训意向表' AND recipient_code='EMP_ZHANG'",String.class);
        formPost(code+"/submit",Map.of("other","越界"),400);
        formPost(code+"/submit",Map.of("topic","待定"),422);
        formPost(code+"/submit",Map.of("topic","项目管理"),200);
    }

    @Test @Transactional void surveyAnswersAndFollowupUseTheOriginalBatch() throws Exception {
        login("EMP_ZHAO");
        var admin=users.findByUserCode("EMP_ZHAO").orElseThrow();
        kernel.upsertObjectType(Map.of("typeCode","FoodSurvey","typeName","食堂问卷"),admin);
        String action="ACTION_FOOD_FEEDBACK";
        var schema=Map.of("fields",java.util.List.of(Map.of("name","feeling","type","textarea","required",true)),
                "autoFields",java.util.List.of("targetCode","surveyWeek"),"collectionOnly",true);
        kernel.upsertActionDefinition(action,Map.of("actionName","提交食堂问卷","targetObjectType","FoodSurvey","formSchema",schema),admin);
        var draft=formPost("preview",Map.of("scopeId",WEST,"actionCode",action,"orgCode","DEPOT_WEST"),200);
        var send=Map.of("requestId",java.util.UUID.randomUUID().toString(),"scopeId",WEST,"actionCode",action,
                "orgCode","DEPOT_WEST","fingerprint",draft.path("fingerprint").asText());
        String batch=formPost("send",send,200).path("batchId").asText();
        assertThat(formPost("send",send,200).path("batchId").asText()).isEqualTo(batch);
        jdbc.update("UPDATE form_distribution SET created_at='2025-12-29 00:10:00+08' WHERE batch_id=?::uuid",batch);
        var query=Map.of("scopeId",WEST,"question","我下发的食堂问卷他们填完了吗");
        assertThat(decide(query).at("/data/reply").asText()).contains("未提交 2 人","张调度","李师傅");
        login("EMP_LI");
        String code=jdbc.queryForObject("SELECT task_code FROM collaboration_task WHERE form_batch=?::uuid AND recipient_code='EMP_LI'",String.class,batch);
        var detail=call(get("/api/events/forms/"+code),200).path("data");
        assertThat(detail.path("fields")).hasSize(1);
        assertThat(askInbox("我的待填表单").path("inbox").findValuesAsText("id")).containsOnlyOnce(code);
        assertThat(askInbox("我的协同消息").path("inbox").findValuesAsText("id")).doesNotContain(code);
        assertThat(detail.at("/automatic/surveyWeek").asText()).isEqualTo("2026-W01");
        formPost(code+"/submit",Map.of("feeling","可以","targetCode","替换"),400);
        formPost(code+"/submit",Map.of("feeling","希望多些清淡的菜"),200);
        assertThat(inbox().findValuesAsText("id")).doesNotContain(code);
        assertThat(decide(query).at("/data/reply").asText()).contains("你已提交").doesNotContain("张调度");
        login("EMP_ZHAO");
        var values=call(get("/api/events/forms/"+code),200).at("/data/values");
        assertThat(values.path("targetCode").asText()).isEqualTo(batch);
        assertThat(values.path("surveyWeek").asText()).isEqualTo("2026-W01");
        var follow=Map.of("scopeId",WEST,"question","他们填完了没有","history",java.util.List.of(
                Map.of("batchId",batch,"question","下发表单","reply","已下发")));
        assertThat(decide(follow).at("/data/reply").asText()).contains("食堂问卷","已提交 1 人","未提交 1 人","未提交：张调度").doesNotContain("清淡");
    }

    @Test void formDistributionAndPrivateResponse() throws Exception {
        login("EMP_ZHAO");
        var request=Map.of("scopeId",WEST,"question","把员工基础信息采集表下发给公交运营一公司全体员工");
        var draft=formPost("preview",request,200);
        assertThat(draft.path("orgCode").asText()).isEqualTo("COMP_BUS_1");
        assertThat(draft.path("people").toString()).contains("EMP_LI","EMP_ZHANG").doesNotContain("EMP_WANG");
        var send=new java.util.HashMap<String,String>();
        send.put("scopeId",WEST);
        send.put("requestId",java.util.UUID.randomUUID().toString());
        for(String key:java.util.List.of("actionCode","orgCode","fingerprint"))send.put(key,draft.path(key).asText());
        formPost("send",send,200);
        formPost("send",send,200);
        send.put("orgCode","GROUP_HQ");
        formPost("send",send,409);
        login("EMP_LI");
        formPost("send",send,400);
        var messages=call(get("/api/events/messages"),200).path("data");
        var tasks=new java.util.ArrayList<String>();
        messages.forEach(m->{if(m.path("formTask").asBoolean())tasks.add(m.path("code").asText());});
        assertThat(tasks).hasSize(1);
        String code=tasks.get(0);
        call(post("/api/events/messages/"+code+"/handle").contentType("application/json")
                .content("{\"action\":\"COMPLETE\",\"result\":\"跳过\"}"),409);
        formPost(code+"/submit",Map.of("education","本科"),400);
        var target=new ModelRegistry.Target("https://example.test","test","local","local","","p");
        doReturn(target).when(llm).resolve(anyString());
        doReturn(new OpenAiCompatibleLlmClient.LlmResponse(true,"local",
            "{\"values\":{\"school\":\"虚构学校\",\"education\":\"本科\",\"joinedOn\":\"2020年6月1日\"}}","",1,1,null))
            .when(llm).chatForDecision(eq(target),anyString());
        var proposal=formPost(code+"/prefill",Map.of("text","本科，2020年6月1日入职"),200);
        assertThat(proposal.path("joinedOn").asText()).isEqualTo("2020-06-01");
        assertThat(proposal.has("school")).isFalse();
        var answers=Map.of("education","本科","joinedOn","2020-06-01","school","测试校名");
        formPost(code+"/submit",answers,200);
        formPost(code+"/submit",answers,409);
        login("EMP_ZHANG");
        call(get("/api/events/forms/"+code),404);
        formPost(code+"/submit",answers,404);
        assertThat(call(get("/api/events/messages"),200).toString()).contains("员工基础信息采集表").doesNotContain(code,"测试校名");
        login("EMP_ZHAO");
        assertThat(call(get("/api/events/forms/"+code),200).at("/data/values/school").asText()).isEqualTo("测试校名");
    }

    @Test void collaborationTasksArePrivateAndIdempotent() throws Exception {
        String base="/api/events/messages";
        login("EMP_ZHANG");
        var options=call(get(base+"/recipients"),200).path("data").toString();
        assertThat(options).contains("EMP_LI").doesNotContain("EMP_WANG","EMP_ZHANG");
        var req=Map.of("requestId",java.util.UUID.randomUUID().toString(),"recipientCode","EMP_LI","content","请确认交接记录");
        var body=json.writeValueAsString(req);
        call(post(base).contentType("application/json").content(body.replace("EMP_LI","EMP_WANG")),400);
        var code=call(post(base).contentType("application/json").content(body),200).at("/data/code").asText();
        assertThat(call(post(base).contentType("application/json").content(body),200).at("/data/code").asText()).isEqualTo(code);
        call(post(base).contentType("application/json").content(body.replace("交接","其他")),409);
        String handle=base+"/"+code+"/handle";
        var start=json.writeValueAsBytes(Map.of("action","START"));
        var finish=json.writeValueAsBytes(Map.of("action","COMPLETE","result","已核对，交接记录齐全"));
        call(post(handle).contentType("application/json").content(start),409);
        login("EMP_WANG");
        assertThat(call(get(base),200).toString()).doesNotContain(code);
        call(post(handle).contentType("application/json").content(finish),409);
        login("EMP_LI");
        int count=call(get(base+"/count"),200).path("data").asInt();
        assertThat(count).isPositive();
        assertThat(askInbox("我的协同消息").path("inbox").findValuesAsText("id")).containsOnlyOnce(code);
        assertThat(call(get(base),200).path("data").toString()).contains(code,"请确认交接记录");
        call(post(handle).contentType("application/json").content(start),200);
        call(post(handle).contentType("application/json").content(start),409);
        call(post(handle).contentType("application/json").content("{\"action\":\"COMPLETE\",\"result\":\" \"}"),400);
        call(post(handle).contentType("application/json").content(finish),200);
        call(post(handle).contentType("application/json").content(finish),409);
        assertThat(inbox().findValuesAsText("id")).doesNotContain(code);
        assertThat(call(get(base+"/count"),200).path("data").asInt()).isEqualTo(count-1);
        login("EMP_ZHANG");
        assertThat(call(get(base),200).path("data").toString()).contains(code,"已核对，交接记录齐全");
    }

    @Test void modelSettingsArePrivate() throws Exception {
        login("EMP_ZHANG");
        var catalog=call(get("/api/agent/llm/catalog"),200).path("data");
        assertThat(catalog.toString()).doesNotContain("\"apiKey\"", "\"baseUrl\"");
        call(get("/api/agent/llm/settings"),403);
        call(put("/api/agent/llm/settings").contentType("application/json").content("{}"),403);
        call(post("/api/agent/llm/ping").contentType("application/json").content("{}"),403);
        login("EMP_ZHAO");
        var settings=call(get("/api/agent/llm/settings"),200).path("data");
        assertThat(settings.path("providers").size()).isPositive();
        assertThat(settings.toString()).doesNotContain("\"apiKey\"");
    }

    @Test void auditIsScopedAndSupervisionDoesNotMutateOrders() throws Exception {
        login("EMP_ZHANG");
        var code=call(post("/api/workspace/demo/incident"),200).at("/data/instanceCode").asText();
        for (var path:java.util.List.of("cases","ledger","performance","replay","logs"))
            call(get("/api/audit/"+path).param("instanceCode",code),403);
        var body=json.writeValueAsBytes(Map.of("instanceCode",code,"note","请反馈进展"));
        call(post("/api/audit/supervise").contentType("application/json").content(body),403);
        login("EMP_WANG");
        assertThat(call(get("/api/audit/cases").param("q",code),200).at("/data/total").asInt()).isEqualTo(1);
        call(get("/api/audit/replay").param("instanceCode","missing"),404);
        call(post("/api/audit/supervise").contentType("application/json").content(body),200);
        call(post("/api/audit/supervise").contentType("application/json").content(body),409);
        var replay=call(get("/api/audit/replay").param("instanceCode",code),200).path("data");
        assertThat(replay.at("/item/status").asText()).isEqualTo("OPEN");
        assertThat(replay.toString()).contains("请反馈进展","initialTitle").doesNotContain("requestHash");
        var blocked=call(get("/api/audit/ledger").param("category","blocked").param("operator","EMP_ZHANG"),200);
        assertThat(blocked.at("/data/counts/blocked").asInt()).isGreaterThanOrEqualTo(6);
        login("EMP_ZHANG");
        assertThat(detail(code,200).path("timeline").toString()).contains("请反馈进展");
        token=null;
        call(post("/api/auth/login").contentType("application/json")
                .content("{\"username\":\"missing-demo-account\",\"password\":\"invalid-test-only\"}"),401);
        login("EMP_ZHAO");
        var failures=call(get("/api/audit/ledger").param("category","login"),200);
        assertThat(failures.at("/data/total").asInt()).isPositive();
        assertThat(failures.toString()).doesNotContain("invalid-test-only","missing-demo-account");
    }

    @Test void compareServerDraftAndFinalDispatch() throws Exception {
        login("EMP_ZHANG");
        var code=call(post("/api/workspace/demo/incident"),200).at("/data/instanceCode").asText();
        var action="ACTION_DISPATCH_WORKORDER";
        var snapshot=Map.of("modelId","local-test","instanceCode",code,"action",action,"scopeId",WEST,
                "planId","PLAN_A","draft",Map.of("planId","PLAN_A","assigneeCode","EMP_LI","resource","R1","priority","URGENT"));
        jdbc.update("""
             INSERT INTO audit_event_log(trace_id,event_type,decision_result,operator_code,operator_name,operator_role,
                 depot_id,target_resource,detail_message,snapshot_payload)
             VALUES ('TEST-TRACE','QUERY_TRACE','ALLOWED','EMP_ZHANG','张调度','DEPOT_DISPATCHER','DEPOT_WEST',?,'模拟模型建议',?::jsonb)
             ""","ONTO_INST:"+code,json.writeValueAsString(snapshot));
        for(String trace:java.util.List.of("INVALID","TEST-TRACE")){
            var body=Map.of("instanceCode",code,"actionCode",action,"scopeId",WEST,"requestId",code,"decisionTrace",trace,
                    "formData",Map.of("planId","PLAN_B","priority","HIGH","assigneeCode","EMP_LI"));
            call(post("/api/actions/verify-execute").contentType("application/json").content(json.writeValueAsBytes(body)),
                    "TEST-TRACE".equals(trace)?200:409);
        }
        login("EMP_WANG");
        var logs=call(get("/api/audit/replay").param("instanceCode",code),200).at("/data/logs");
        var last=logs.get(logs.size()-1);
        assertThat(last.at("/changes/planId/before").asText()).isEqualTo("PLAN_A");
        assertThat(last.at("/changes/planId/after").asText()).isEqualTo("PLAN_B");
        assertThat(last.path("changes").size()).isEqualTo(3);
        assertThat(last.at("/data/decisionTrace").asText()).isEqualTo("TEST-TRACE");
        var stats=call(get("/api/audit/performance"),200).at("/data/stats/0");
        assertThat(stats.path("edited").asInt()).isPositive();
        assertThat(stats.path("compared").asInt()).isPositive();
    }

    private JsonNode inbox() throws Exception {
        return call(get("/api/events/inbox"),200).path("data");
    }

    private JsonNode askInbox(String question) throws Exception {
        var answer=decide(Map.of("scopeId",WEST,"question",question)).path("data");
        assertThat(answer.at("/meta/tool").asText()).isEqualTo("TODOS");
        assertThat(answer.at("/meta/calls")).isEmpty();
        assertThat(answer.path("action").asText()).isEmpty();
        return answer;
    }

    @Test @Transactional void repairWithoutHandoverStillAppearsInPersonalInbox() throws Exception {
        // Close the seed task inside this rolled-back test so the no-handover branch is exercised.
        login("EMP_LI");
        if ("DISPATCHING".equals(detail("INC-WEST-2026-001",200).at("/graph/center/status").asText())) {
            submit("ACTION_REPAIR_FEEDBACK","INC-WEST-2026-001","inbox-close-seed",Map.of("close","true",
                    "estimatedRecoveryTime","2030-01-01T12:00","repairProgress","已完成","busVoltageV","0","insulationMohm","800"),200);
        }
        login("EMP_ZHANG");
        var code=restartTransitDemo();
        assertThat(inbox().findValuesAsText("id")).containsOnlyOnce(code);
        submit("ACTION_DISPATCH_WORKORDER",code,code+"-assigned",Map.of("planId","PLAN_B","priority","URGENT",
                "assigneeCode","EMP_LI","estimatedRecoveryTime","2030-01-01T12:00"),200);
        assertThat(inbox().findValuesAsText("id")).doesNotContain(code);
        login("EMP_LI");
        var current=inbox();
        assertThat(current.findValuesAsText("id")).containsOnlyOnce(code);
        assertThat(askInbox("我今天还有哪些事情需要处理？").path("inbox")).isEqualTo(current);
        var assigned=askInbox("帮我查询一下当前分配给我的维修工单。").path("inbox");
        assertThat(assigned.findValuesAsText("id")).contains(code);
        assertThat(assigned.findValuesAsText("kind")).containsOnly("repair");
        var handovers=askInbox("我现在有哪些交接待办需要处理？");
        assertThat(handovers.path("inbox").findValuesAsText("id")).doesNotContain(code);
        assertThat(handovers.path("inbox")).isEmpty();
        assertThat(handovers.path("reply").asText()).contains("暂无交接待办","在办维修工单");
        assertThat(handovers.path("relatedRepairs").findValuesAsText("id")).containsOnlyOnce(code);
        submit("ACTION_REPAIR_FEEDBACK",code,code+"-progress",Map.of("close","false","repairProgress","正在检查"),200);
        assertThat(inbox().findValuesAsText("id")).containsOnlyOnce(code);
        login("EMP_WANG");
        assertThat(inbox().findValuesAsText("id")).doesNotContain(code);
        var supervisor=askInbox("我现在有什么待办？各场站还有哪些需要我关注的问题？");
        assertThat(supervisor.path("reply").asText()).contains("监管关注","不计入个人待办");
        assertThat(supervisor.path("inbox").findValuesAsText("id")).doesNotContain(code);
        assertThat(call(get("/api/events/incidents"),200).path("data").toString()).contains(code);
    }

    @Test void handover() throws Exception {
        login("EMP_ZHANG");
        assertThat(call(get("/api/workspace/scopes"),200).path("data")).hasSize(1);
        call(get("/api/workspace/bootstrap").param("scopeId","STATION_WATER_N1/WATER"),403);
        var upload=new MockMultipartFile("file","input.txt","text/plain","test".getBytes());
        assertThat(call(multipart("/api/workspace/attachments").file(upload).param("scopeId",WEST),200)
                .at("/data/preview").asText()).contains("test");
        var code=call(post("/api/workspace/demo/incident"),200).at("/data/instanceCode").asText();
        var fresh=detail(code,200);
        assertThat(fresh.path("plans")).hasSize(2);
        assertThat(fresh.at("/graph/nodes").findValuesAsText("label"))
                .anyMatch(label -> label.contains("电量")).noneMatch(label -> label.startsWith("RULE-"));
        assertThat(fresh.at("/graph/center/properties/dispatchNote").isMissingNode()).isTrue();
        assertThat(fresh.at("/graph/center/properties/repairProgress").isMissingNode()).isTrue();
        login("EMP_LI");
        detail(code,404);
        login("EMP_ZHANG");
        var fields=Map.of("planId","PLAN_A","resource","AST-WEST-88295","assigneeCode","EMP_LI","priority","URGENT");
        var invalid=new java.util.HashMap<>(fields);
        invalid.put("estimatedRecoveryTime","invalid");
        submit("ACTION_DISPATCH_WORKORDER",code,code,invalid,400);
        assertThat(detail(code,200).at("/graph/center/status").asText()).isEqualTo("OPEN");
        var result=submit("ACTION_DISPATCH_WORKORDER",code,code,fields,200);
        assertThat(result.at("/data/detail").asText()).contains("李师傅","特急","方案 A");
        assertThat(submit("ACTION_DISPATCH_WORKORDER",code,code,fields,200).path("data")).isEqualTo(result.path("data"));
        submit("ACTION_DISPATCH_WORKORDER",code,code+"-2",fields,409);
        login("EMP_LI");
        assertThat(detail(code,200).at("/graph/pendingTodos")).hasSize(1);
        var pending=askInbox("我现在还有哪些事情需要处理？").path("inbox");
        assertThat(pending.findValuesAsText("id")).containsOnlyOnce(code);
        assertThat(askInbox("交接待办").path("inbox").findValuesAsText("id")).containsOnlyOnce(code);
        assertThat(inbox()).isEqualTo(pending);
        var assigned=call(get("/api/events/incidents"),200).path("data");
        assertThat(assigned.toString()).contains(code,"\"handover\":true").doesNotContain("affectedPassengers","INC-EAST");
        assertThat(detail(code,200).path("priority").asText()).isEqualTo("URGENT");
        submit("ACTION_REPAIR_FEEDBACK",code,code+"-3",Map.of("close","true","estimatedRecoveryTime","2030-01-01T12:00",
                "repairProgress","已完成","busVoltageV","0","insulationMohm","800"),200);
        assertThat(detail(code,200).at("/graph/pendingTodos")).isEmpty();
        assertThat(inbox().findValuesAsText("id")).doesNotContain(code);
        var completed=call(get("/api/events/incidents"),200).path("data");
        assertThat(completed.findValues("event")).anyMatch(e -> code.equals(e.path("instanceCode").asText())
                && "2030-01-01T12:00".equals(e.at("/properties/estimatedRecoveryTime").asText()));
        login("EMP_WANG");
        assertThat(detail(code,200).at("/graph/center/status").asText()).isEqualTo("CLOSED");
        submit("ACTION_DISPATCH_WORKORDER",code,code+"-4",fields,403);
        var replay=call(get("/api/audit/replay").param("instanceCode",code),200).path("data");
        assertThat(replay.at("/names/EMP_LI/title").asText()).contains("李师傅");
        assertThat(replay.at("/names/AST-WEST-88295/title").asText()).contains("88295");
        assertThat(replay.path("names").findValuesAsText("title")).anyMatch(title -> title.contains("电量"));
        assertThat(replay.toString()).contains("RULE-SAFE-01","RULE-MAINT-08","RESOLVED","receiptNo")
                .doesNotContain("requestHash","repairProgress");
        var kpi=call(get("/api/audit/performance").param("days","7"),200);
        assertThat(kpi.at("/data/stats/0/completed").asInt()).isPositive();
        call(get("/api/audit/performance").param("days","0"),400);
    }

    @Test @Transactional void newlyPublishedActionUsesSchemaAndRolePermissions() throws Exception {
        jdbc.update("""
            INSERT INTO onto_object_type(type_code,type_name,industry_domain,adapter_mode,field_schema,role_view_config)
            VALUES('RoomBooking','会议室预约','GENERAL','HOSTED_LEDGER','[{"key":"room","label":"会议室"}]','{}')
            """);
        jdbc.update("""
            INSERT INTO action_definition(action_code,action_name,target_object_type,adapter_mode,form_schema)
            VALUES('BOOK_ROOM','预约会议室','RoomBooking','HOSTED_LEDGER',
                   '{"fields":[{"name":"room","required":true,"ask":true}]}')
            """);
        login("EMP_ZHANG");
        submit("BOOK_ROOM","","test-no-access",Map.of("room","会议室A"),403);
        login("EMP_ZHAO");
        submit("BOOK_ROOM","","test-empty-room",Map.of(),400);
        var result=submit("BOOK_ROOM","","test-new-room",Map.of("room","会议室A"),200).path("data");
        assertThat(result.path("detail").asText()).contains("已保存到本地台账");
        assertThat(jdbc.queryForObject("""
                SELECT properties->>'room' FROM onto_object_instance WHERE instance_code=? AND object_type_code='RoomBooking'
                """,String.class,result.path("instanceCode").asText())).isEqualTo("会议室A");
    }

    @Test @Transactional void confirmedFormRequiresOfficialReceiptAndUsesAuthenticatedApplicant() throws Exception {
        login("EMP_ZHANG");
        var day=WorkspaceForm.today().plusDays(1).toString();
        var form=Map.of("startDate",day,"endDate",day,"period","FULL","leaveType","PERSONAL","reason","家事");
        String action="ACTION_OA_LEAVE";
        submit(action,"","test-missing-field",Map.of("startDate",day),400);
        var forged=new java.util.HashMap<>(form);
        forged.put("applicantCode","EMP_LI");
        submit(action,"","test-forged-user",forged,400);
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        String base="http://127.0.0.1:"+server.getAddress().getPort();
        jdbc.update("UPDATE sys_connector_config SET base_url=? WHERE connector_code='CONN_OA_LEAVE'",base);
        var writes=new AtomicInteger();
        var checks=new AtomicInteger();
        var requests=new java.util.concurrent.ConcurrentLinkedQueue<JsonNode>();
        server.createContext("/",exchange->{
            var request=json.readTree(exchange.getRequestBody());
            String payload;
            if(!"Bearer local-test".equals(exchange.getRequestHeaders().getFirst("Authorization"))) payload="{}";
            else if (exchange.getRequestURI().getPath().equals("/check")) {
                payload="{\"code\":0,\"data\":{\"hasShiftConflict\":"+(checks.incrementAndGet()==1)+"}}";
            } else {
                requests.add(request);
                payload=switch(writes.incrementAndGet()){
                    case 1 -> "{\"code\":5}";
                    case 2 -> "{\"code\":0,\"data\":{\"status\":\"APPROVED\"}}";
                    default -> "{\"code\":\"0\",\"data\":{\"status\":\"ACCEPTED\",\"externalRefNo\":\"TEST-42\"}}";
                };
            }
            var bytes=payload.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        var props=environment.getPropertySources();
        props.addFirst(new MapPropertySource("test-connector",Map.of("BAIZE_CONN_OA_LEAVE_WRITE_URL",base+"/leave/submit",
                "BAIZE_CONN_OA_LEAVE_CHECK_URL",base+"/check","BAIZE_CONN_OA_LEAVE_TOKEN","local-test")));
        try {
            submit(action,"","test-shift-conflict",form,422);
            assertThat(writes.get()).isZero();
            submit(action,"","test-denial-id",form,422);
            submit(action,"","test-no-ref-id",form,502);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM onto_object_instance WHERE external_ref_no='TEST-42'",Integer.class)).isZero();
            var result=submit(action,"","test-success-id",form,200).path("data");
            assertThat(result.path("receiptNo").asText()).isEqualTo("TEST-42");
            assertThat(result.path("detail").asText()).contains("等待审批").doesNotContain("已通过");
            assertThat(submit(action,"","test-success-id",form,200).path("data")).isEqualTo(result);
            assertThat(writes.get()).isEqualTo(3);
            var sent=requests.element();
            assertThat(sent.at("/payload/emp_no").asText()).isEqualTo("EMP_ZHANG");
            assertThat(sent.at("/payload/vacation_type").asText()).isEqualTo("PERSONAL");
            assertThat(sent.at("/payload/leave_range/endDate").asText()).isEqualTo(day);
        } finally {
            server.stop(0);
            props.remove("test-connector");
        }
    }
    private String testDraft(String owner,Map<String,?> payload) throws Exception {
        String code="P0-"+java.util.UUID.randomUUID();
        jdbc.update("""
            INSERT INTO extraction_draft(draft_code,draft_title,industry_domain,source_materials,draft_payload,status,created_by)
            VALUES (?, 'P0 验收','TRANSIT','[]',?::jsonb,'DRAFT',?)
            """,code,json.writeValueAsString(payload),owner);
        return "/api/extraction/drafts/"+code;
    }

    private JsonNode publish(String path,Map<String,?> selection,int expected) throws Exception {
        return call(post(path+"/publish").contentType("application/json")
                .content(json.writeValueAsBytes(selection)),expected);
    }

    @Test @Transactional void directWritesCannotChangeOrdersAndDraftsArePrivate() throws Exception {
        for(String role:java.util.List.of("EMP_WANG","EMP_ZHANG","EMP_ZHAO")){
            login(role);
            call(put("/api/ontology/instances/INC-WEST-2026-001").contentType("application/json")
                    .content("{\"status\":\"CLOSED\"}"),403);
            call(post("/api/ontology/instances").contentType("application/json")
                    .content("{\"title\":\"不可直接创建工单\"}"),403);
        }
        String other=testDraft("EMP_LI",Map.of("summary","他人未发布的资料"));
        assertThat(call(get("/api/extraction/drafts"),200).toString()).doesNotContain("他人未发布的资料");
        call(put(other).contentType("application/json").content("{}"),404);
        call(post(other+"/impact-scan"),404);
        publish(other,Map.of(),404);
        call(delete(other),404);
    }

    @Test @Transactional void publishedHardRuleFiltersCandidatesAndRejectsSpoofedSoc() throws Exception {
        login("EMP_ZHAO");
        String path=testDraft("EMP_ZHAO",Map.of("rule",Map.of("ruleCode","RULE-P0-SOC",
                "ruleName","65% 校验","spelExpression","#form.backupVehicleSoc < 65",
                "originalText","低于65%禁止派车","boundActionCode","ACTION_DISPATCH_WORKORDER")));
        publish(path,Map.of("includeRule",true),200);
        assertThat(jdbc.queryForObject("SELECT industry_domain||target_object_type FROM rule_definition WHERE rule_code='RULE-P0-SOC'",String.class))
                .isEqualTo("TRANSITIncident");
        jdbc.update("UPDATE extraction_draft SET draft_payload=jsonb_set(draft_payload,'{rule,spelExpression}',to_jsonb(?::text)) WHERE draft_code=?",
                "#form.backupVehicleSoc < 75",path.substring(path.lastIndexOf('/')+1));
        publish(path,Map.of("includeRule",true,"expectedRuleVersion",1),200);
        assertThat(jdbc.queryForObject("SELECT spel_expression FROM rule_definition WHERE rule_code='RULE-P0-SOC'",String.class))
                .endsWith("< 75");
        publish(path,Map.of("includeRule",true,"expectedRuleVersion",1),409);
        var restored=call(post("/api/rules/RULE-P0-SOC/restore/2"),200);
        assertThat(restored.at("/data/ruleVersion").asInt()).isEqualTo(3);
        login("EMP_ZHANG");
        var code=call(post("/api/workspace/demo/incident"),200).at("/data/instanceCode").asText();
        var fields=Map.of("planId","PLAN_A","resource","AST-WEST-88295","assigneeCode","EMP_LI",
                "backupVehicleSoc","99","priority","HIGH");
        String change="UPDATE onto_object_instance SET status='STANDBY',properties=jsonb_set(properties,'{socOrPressure}',to_jsonb(?::text)) WHERE instance_code='AST-WEST-88295'";
        jdbc.update(change,"64%");
        assertThat(detail(code,200).at("/graph/nodes").toString()).contains("INELIGIBLE");
        submit("ACTION_DISPATCH_WORKORDER",code,code+"-deny",fields,422);
        jdbc.update(change,"65%");
        assertThat(detail(code,200).at("/graph/nodes").toString()).doesNotContain("INELIGIBLE");
        var accepted=submit("ACTION_DISPATCH_WORKORDER",code,code+"-ok",fields,200);
        assertThat(accepted.at("/data/ruleVersions/RULE-P0-SOC").asInt()).isEqualTo(3);
        // An updated definition cannot replace the version used by the receipt.
        var oldName=jdbc.queryForObject("SELECT rule_name FROM rule_definition WHERE rule_code='RULE-SAFE-01'",String.class);
        var key="RULE-SAFE-01@"+accepted.at("/data/ruleVersions/RULE-SAFE-01").asInt();
        jdbc.update("UPDATE rule_definition SET rule_name='更新后的派车要求' WHERE rule_code='RULE-SAFE-01'");
        login("EMP_WANG");
        var replay=call(get("/api/audit/replay").param("instanceCode",code),200).path("data");
        assertThat(replay.path("names").path(key).path("title").asText()).isEqualTo(oldName);
        var ledger=call(get("/api/audit/ledger").param("q",code),200).path("data");
        assertThat(ledger.path("names").path(key).path("title").asText()).isEqualTo(oldName);
        assertThat(ledger.path("items").get(0).has("versions")).isFalse();
        jdbc.update("UPDATE sys_role SET default_kb_ids='[]'::jsonb WHERE role_code='GROUP_SUPERVISOR'");
        login("EMP_WANG");
        var limited=call(get("/api/audit/replay").param("instanceCode",code),200).path("data");
        assertThat(limited.path("names").has(key)).isFalse();
    }

    @Test @Transactional void reviewIsMandatoryAndEachSheetImportsOnceWithItsOwnFields() throws Exception {
        login("EMP_ZHAO");
        doReturn(OpenAiCompatibleLlmClient.LlmResponse.unavailable("offline")).when(llm)
                .chatForExtraction(anyString(),anyString(),anyString());
        var bytes=new java.io.ByteArrayOutputStream();
        try(var book=new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            var cars=book.createSheet("车辆");
            var titles=cars.createRow(0);
            titles.createCell(0).setCellValue("编号");
            titles.createCell(1).setCellValue("数量");
            for(int i=1;i<=51;i++) {
                var row=cars.createRow(i);
                row.createCell(0).setCellValue("车-"+i);
                row.createCell(1).setCellValue(i);
            }
            var teams=book.createSheet("班组");
            teams.createRow(0).createCell(0).setCellValue("名称");
            teams.createRow(1).createCell(0).setCellValue("值班组");
            book.write(bytes);
        }
        var upload=new org.springframework.mock.web.MockMultipartFile("file","batch.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",bytes.toByteArray());
        var source=call(multipart("/api/extraction/upload-material").file(upload),200).path("data");
        assertThat(source.at("/excelReport/validRows").asInt()).isEqualTo(52);
        var request=Map.of("industryDomain","TRANSIT","materials",java.util.List.of(source));
        var draft=call(post("/api/extraction/extract").contentType("application/json")
                .content(json.writeValueAsBytes(request)),200).path("data");
        assertThat(draft.at("/draftPayload/hostedSheets")).hasSize(2);
        assertThat(draft.at("/draftPayload/hostedInstances/50/编号").asText()).isEqualTo("车-51");
        String path="/api/extraction/drafts/"+draft.path("draftCode").asText();
        var items=java.util.List.of(
                Map.of("typeCode","P0Vehicles","typeName","车辆清单","fieldSchema",java.util.List.of(
                        Map.of("key","code","required",true),Map.of("key","qty","type","number"))),
                Map.of("typeCode","P0Teams","typeName","班组","fieldSchema",java.util.List.of(Map.of("key","name","required",true))));
        var edited=Map.of("objectTypes",items,"_extractMeta",Map.of("llmUsed",true));
        var result=call(put(path).contentType("application/json").content(json.writeValueAsBytes(Map.of("draftPayload",edited))),200);
        assertThat(result.at("/data/draftPayload/_extractMeta/llmUsed").asBoolean()).isFalse();
        var plans=java.util.List.of(Map.of("typeCode","P0Vehicles","columns",Map.of("code","编号","qty","数量"),"depotId","DEPOT_WEST"),
                Map.of("typeCode","P0Teams","columns",Map.of("name","名称"),"depotId","DEPOT_EAST"));
        publish(path,Map.of("sheetBindings",plans),400);
        publish(path,Map.of("fallbackReviewed",true,"objectTypeCodes",java.util.List.of(),"sheetBindings",plans),400);
        var options=Map.of("fallbackReviewed",true,"sheetBindings",plans);
        assertThat(publish(path,options,200).at("/data/publishedInstances").asInt()).isEqualTo(52);
        publish(path,options,409);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM onto_object_instance WHERE object_type_code='P0Vehicles' AND depot_id='DEPOT_WEST' AND jsonb_typeof(properties->'qty')='number'",Integer.class)).isEqualTo(51);
        assertThat(jdbc.queryForObject("SELECT properties->>'code' FROM onto_object_instance WHERE object_type_code='P0Vehicles' AND properties->>'qty'='51'",String.class)).isEqualTo("车-51");
        assertThat(jdbc.queryForObject("SELECT properties->>'name' FROM onto_object_instance WHERE object_type_code='P0Teams' AND depot_id='DEPOT_EAST'",String.class)).isEqualTo("值班组");
    }

    @Test @Transactional void manualDispatchRechecksRulesAndReturnsOneReceiptWithoutModel() throws Exception {
        login("EMP_ZHANG");
        var code=call(post("/api/workspace/demo/incident"),200).at("/data/instanceCode").asText();
        var fields=new java.util.HashMap<>(Map.of("planId","PLAN_B","priority","HIGH","assigneeCode","EMP_LI",
                "ruleFingerprint",detail(code,200).path("ruleFingerprint").asText()));
        String action="ACTION_DISPATCH_WORKORDER";
        jdbc.update("UPDATE rule_definition SET rule_name='修改后的调度规则' WHERE rule_code='RULE-SAFE-01'");
        assertThat(submit(action,code,code+"-old",fields,409).path("message").asText()).contains("规章");
        assertThat(detail(code,200).at("/graph/center/status").asText()).isEqualTo("OPEN");
        fields.put("ruleFingerprint",detail(code,200).path("ruleFingerprint").asText());
        var receipt=submit(action,code,code+"-new",fields,200).path("data");
        assertThat(receipt.path("dispatchMode").asText()).isEqualTo("MANUAL");
        assertThat(receipt.has("decisionTrace")).isFalse();
        assertThat(receipt.path("detail").asText()).contains("人工派单给 李师傅");
        assertThat(submit(action,code,code+"-new",fields,200).at("/data/receiptNo")).isEqualTo(receipt.path("receiptNo"));
        login("EMP_WANG");
        var replay=call(get("/api/audit/replay").param("instanceCode",code),200).path("data");
        assertThat(replay.findValuesAsText("dispatchMode")).containsExactly("MANUAL");
        login("EMP_LI");
        assertThat(askInbox("交接待办").path("inbox").findValuesAsText("id")).containsOnlyOnce(code);
    }

    @Test @Transactional void connectorCheckDoesNotClaimExternalHealthOrLatency() throws Exception {
        login("EMP_ZHAO");
        var check=call(post("/api/ontology/connectors/probe").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("connectorCode","CONN_OA_LEAVE"))),200).path("data");
        assertThat(check.path("checkScope").asText()).isEqualTo("LOCAL_CONFIG");
        assertThat(check.path("externalStatus").asText()).isEqualTo("UNVERIFIED");
        assertThat(check.has("healthy") || check.has("latencyMs")).isFalse();
    }

    @Test @Transactional void changedRulesInvalidateDecisionBeforeDispatch() throws Exception {
        login("EMP_ZHANG");
        var code=call(post("/api/workspace/demo/incident"),200).at("/data/instanceCode").asText();
        String fingerprint=detail(code,200).path("ruleFingerprint").asText();
        assertThat(fingerprint).isNotBlank();
        String action="ACTION_DISPATCH_WORKORDER";
        var snapshot=Map.of("instanceCode",code,"action",action,"scopeId",WEST,"ruleFingerprint",fingerprint);
        jdbc.update("""
             INSERT INTO audit_event_log(trace_id,event_type,decision_result,operator_code,operator_name,operator_role,
                 depot_id,target_resource,detail_message,snapshot_payload)
             VALUES ('P0-STALE','QUERY_TRACE','ALLOWED','EMP_ZHANG','张调度','DEPOT_DISPATCHER','DEPOT_WEST',?,'建议',?::jsonb)
             ""","ONTO_INST:"+code,json.writeValueAsString(snapshot));
        jdbc.update("UPDATE rule_definition SET rule_name='新版派车规则' WHERE rule_code='RULE-SAFE-01'");
        assertThat(detail(code,200).path("ruleFingerprint").asText()).isNotEqualTo(fingerprint);
        var body=Map.of("instanceCode",code,"actionCode",action,"scopeId",WEST,"requestId",code,"decisionTrace","P0-STALE",
                "formData",Map.of("planId","PLAN_B","priority","HIGH","assigneeCode","EMP_LI"));
        call(post("/api/actions/verify-execute").contentType("application/json").content(json.writeValueAsBytes(body)),409);
        assertThat(detail(code,200).at("/graph/center/status").asText()).isEqualTo("OPEN");
    }

    @Test @Transactional void newlyBoundRepairRuleBlocksClosureBeforeResolvingTodos() throws Exception {
        login("EMP_ZHAO");
        var path=testDraft("EMP_ZHAO",Map.of("rule",Map.of("ruleCode","RULE-P0-REPAIR",
                "ruleName","关单验收","spelExpression","#form.close == true && #form.busVoltageV > 5",
                "boundActionCode","ACTION_REPAIR_FEEDBACK")));
        publish(path,Map.of("includeRule",true),200);
        login("EMP_ZHANG");
        var code=call(post("/api/workspace/demo/incident"),200).at("/data/instanceCode").asText();
        submit("ACTION_DISPATCH_WORKORDER",code,code,Map.of("planId","PLAN_B","priority","HIGH","assigneeCode","EMP_LI"),200);
        login("EMP_LI");
        var form=Map.of("close","true","estimatedRecoveryTime","2030-01-01T12:00",
                "repairProgress","已完成","busVoltageV","6","insulationMohm","800");
        var rejected=submit("ACTION_REPAIR_FEEDBACK",code,code+"-repair",form,422);
        assertThat(rejected.path("code").asText()).isEqualTo("RULE_VIOLATION");
        assertThat(rejected.path("message").asText()).doesNotContain("RULE-P0-REPAIR","关单验收");
        assertThat(detail(code,200).at("/graph/pendingTodos")).hasSize(1);
        var corrected=new java.util.HashMap<>(form);
        corrected.put("busVoltageV","5");
        submit("ACTION_REPAIR_FEEDBACK",code,code+"-fixed",corrected,200);
        assertThat(detail(code,200).at("/graph/pendingTodos")).isEmpty();
    }

    // No enclosing test transaction: verify the publication transaction itself rolls back.
    @Test void invalidSecondSheetRollsBackFirstSheetAndTypes() throws Exception {
        login("EMP_ZHAO");
        var fields=java.util.List.of(Map.of("key","qty","type","number","required",true));
        var items=java.util.List.of(Map.of("typeCode","P0BatchOne","typeName","首表","fieldSchema",fields),
                Map.of("typeCode","P0BatchTwo","typeName","次表","fieldSchema",fields));
        var sheets=java.util.List.of(Map.of("name","首表","offset",0,"count",1),Map.of("name","次表","offset",1,"count",1));
        var rows=java.util.List.of(Map.of("数量","1"),Map.of("数量","bad"));
        var path=testDraft("EMP_ZHAO",Map.of("objectTypes",items,"hostedInstances",rows,"hostedSheets",sheets));
        var bindings=items.stream().map(item->Map.of("typeCode",item.get("typeCode"),
                "columns",Map.of("qty","数量"),"depotId","DEPOT_WEST")).toList();
        try {
            assertThat(publish(path,Map.of("sheetBindings",bindings),400).toString()).contains("次表");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM onto_object_instance WHERE object_type_code IN ('P0BatchOne','P0BatchTwo')",Integer.class)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM onto_object_type WHERE type_code IN ('P0BatchOne','P0BatchTwo')",Integer.class)).isZero();
        } finally {
            call(delete(path),200);
        }
    }

    private String restartTransitDemo() throws Exception {
        return call(post("/api/workspace/demo/incident").param("resetPrevious","true"),200)
                .at("/data/instanceCode").asText();
    }

    @Test @Transactional void restartingTransitDemoReleasesCarCancelsHandoverAndPreservesAudit() throws Exception {
        login("EMP_ZHANG");
        // Reproduce a legacy water rule published to GENERAL in an existing demo database.
        jdbc.update("""
            UPDATE rule_definition SET industry_domain='GENERAL',target_object_type=NULL,
                spel_expression='#incident.pressureMpa != null && #incident.pressureMpa < 0.28 && #incident.durationMin >= 3'
            WHERE rule_code='RULE-WATER-07'
            """);
        String first=restartTransitDemo();
        var fields=Map.of("planId","PLAN_A","resource","AST-WEST-88295","assigneeCode","EMP_LI","priority","HIGH");
        submit("ACTION_DISPATCH_WORKORDER",first,first+"-first",fields,200);
        String status="SELECT status FROM onto_object_instance WHERE instance_code=?";
        assertThat(jdbc.queryForObject(status,String.class,"AST-WEST-88295")).isEqualTo("RESERVED");
        assertThat(detail(first,200).at("/graph/pendingTodos")).hasSize(1);
        login("EMP_LI");
        call(post("/api/workspace/demo/incident").param("resetPrevious","true"),403);
        assertThat(jdbc.queryForObject(status,String.class,"AST-WEST-88295")).isEqualTo("RESERVED");
        login("EMP_ZHANG");
        var next=restartTransitDemo();
        assertThat(next).isNotEqualTo(first);
        assertThat(jdbc.queryForObject(status,String.class,first)).isEqualTo("DEMO_RESET");
        assertThat(jdbc.queryForObject(status,String.class,next)).isEqualTo("OPEN");
        assertThat(jdbc.queryForObject(status,String.class,"AST-WEST-88295")).isEqualTo("STANDBY");
        assertThat(jdbc.queryForObject("SELECT status FROM handover_todo WHERE related_instance_code=?",String.class,first)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_event_log WHERE target_resource=? AND event_type='DEMO_RESET'",Integer.class,"ONTO_INST:"+first)).isOne();
        assertThat(call(get("/api/workspace/bootstrap").param("scopeId",WEST),200).at("/data/events").toString())
                .contains(next,"INC-WEST-2026-002").doesNotContain(first);
        assertThat(detail(next,200).at("/graph/nodes").toString()).contains("STANDBY").doesNotContain("INELIGIBLE");
        submit("ACTION_DISPATCH_WORKORDER",next,next+"-second",fields,200);
        login("EMP_LI");
        submit("ACTION_REPAIR_FEEDBACK",first,first+"-stale",Map.of("repairProgress","旧窗口"),409);
        assertThat(jdbc.queryForObject(status,String.class,"AST-WEST-88295")).isEqualTo("RESERVED");
        login("EMP_ZHANG");
        var third=restartTransitDemo();
        submit("ACTION_DISPATCH_WORKORDER",third,third+"-b",
                Map.of("planId","PLAN_B","assigneeCode","EMP_LI","priority","HIGH"),200);
    }

    @Test @Transactional void resetDoesNotFreeAnAssetHeldByOrdinaryOrder() throws Exception {
        login("EMP_ZHANG");
        var first=restartTransitDemo();
        submit("ACTION_DISPATCH_WORKORDER",first,first+"-a",
                Map.of("planId","PLAN_A","resource","AST-WEST-88295","assigneeCode","EMP_LI","priority","HIGH"),200);
        jdbc.update("""
            UPDATE onto_object_instance SET status='IN_PROGRESS',
                properties=properties||'{"backupAssetCode":"AST-WEST-88295"}'::jsonb
            WHERE instance_code='INC-WEST-2026-002'
            """);
        restartTransitDemo();
        String status="SELECT status FROM onto_object_instance WHERE instance_code=?";
        assertThat(jdbc.queryForObject(status,String.class,"INC-WEST-2026-002")).isEqualTo("IN_PROGRESS");
        assertThat(jdbc.queryForObject(status,String.class,"AST-WEST-88295")).isEqualTo("RESERVED");
    }
}
