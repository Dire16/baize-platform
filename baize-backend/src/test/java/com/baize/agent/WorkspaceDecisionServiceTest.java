package com.baize.agent;

import com.baize.adapter.OntoObjectRecord;
import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.knowledge.KnowledgeBaseService;
import com.baize.ontology.OntologyKernelService;
import com.baize.security.FourDimPermissionGuard;
import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkspaceDecisionServiceTest {
    private final ObjectMapper json=new ObjectMapper();
    private final LlmProperties config=new LlmProperties();
    private final OpenAiCompatibleLlmClient llm=spy(new OpenAiCompatibleLlmClient(config,json,mock(ModelRegistry.class)));
    private final WorkspaceService workspace=mock(WorkspaceService.class);
    private final OntologyKernelService ontology=mock(OntologyKernelService.class);
    private final FourDimPermissionGuard guard=mock(FourDimPermissionGuard.class);
    private final AuditLogService audit=mock(AuditLogService.class);
    private final WorkspaceCatalog catalog=mock(WorkspaceCatalog.class);
    private final KnowledgeBaseService knowledge=mock(KnowledgeBaseService.class);
    private final WorkspaceDecisionService service=new WorkspaceDecisionService(workspace,ontology,
            knowledge,guard,llm,json,audit,catalog,mock(com.baize.events.FormProgressService.class),mock(com.baize.events.InboxService.class));
    private final UserContext user=UserContext.builder().userCode("D").roleName("调度").allowedActions(List.of("ALL")).build();
    private final WorkspaceService.Scope scope=new WorkspaceService.Scope("west","城西","D1","TRANSIT");
    private final WorkspaceDecisionService.Request request=new WorkspaceDecisionService.Request(
            "west","帮我权衡一下","I1",false,List.of(),null,null,null);
    private final Queue<String> answers=new ArrayDeque<>();
    private final List<String> prompts=new ArrayList<>();

    @BeforeEach void init(){
        doAnswer(i->new ModelRegistry.Target("https://example.test",config.isEnabled()?"test":"","alpha","test","","p"))
                .when(llm).resolve(anyString());
        config.setApiKey("test-only");
        config.setBaseUrl("http://127.0.0.1:1");
        doAnswer(invocation->{
            prompts.add(invocation.getArgument(1).toString());
            return new OpenAiCompatibleLlmClient.LlmResponse(true,"test",answers.remove(),"",200,90,null);
        }).when(llm).chatForDecision(any(ModelRegistry.Target.class),anyString());
        var event=OntoObjectRecord.builder().title("测试").instanceCode("I1").severity("HIGH").status("OPEN")
                .authorizedActions(List.of("ACTION_DISPATCH_WORKORDER")).properties(Map.of("private","excluded-value")).build();
        var dispatch=new WorkspaceCatalog.Action("ACTION_DISPATCH_WORKORDER","派单","调度",List.of(),false,List.of(),"HOSTED_LEDGER","",List.of());
        var incident=new WorkspaceCatalog.Type("Incident","事件","告警",List.of(),List.of(),List.of(dispatch));
        when(catalog.load(user,scope)).thenReturn(Map.of("Incident",incident));
        when(workspace.requireScope(user,"west")).thenReturn(scope);
        when(workspace.incident(user,scope,"I1")).thenReturn(event);
        when(ontology.queryInstances(eq("Incident"),anyMap(),eq(user))).thenReturn(List.of(event));
        when(workspace.detail(scope,"I1",user)).thenReturn(Map.of(
                "graph",Map.of("center",event,"nodes",List.of(Map.of("category","asset","id","R1","status","STANDBY"))),
                "plans",List.of(Map.of("planId","PLAN_A","metrics",List.of("120元")),Map.of("planId","PLAN_B","metrics",List.of("0元"))),
                "assignees",List.of(Map.of("userCode","U1"))));
    }

    @Test void personalInboxShortcutsDoNotStealSpecificActionsOrSurveyProgress(){
        for (String question: List.of("我的待办","把我的待办全部列出来","我今天还有哪些事没办完？","我还有哪些待处理的工单",
                "我现在有哪些交接待办需要处理？","我的待填表单","帮我查询一下当前分配给我的维修工单。"))
            assertThat(InboxQuery.matches(question)).as(question).isTrue();
        for (String question: List.of("请给李师傅发送待办，核对恢复时间","我下发的问卷谁没填","帮我回填维修进度",
                "查询上月已关闭的维修工单","分析粤A·88210的工单","查看李师傅的待办","把我的待办发给负责人"))
            assertThat(InboxQuery.matches(question)).as(question).isFalse();
    }

    @Test void messageRouteOnlyUsesExcerptsAndDoesNotTreatQuestionsAsNotifications(){
        answers.add("""
                {"tool":"MESSAGE","values":{"recipient":"李师傅","content":"模型编造的内容"}}
                """);
        var req=new WorkspaceDecisionService.Request("west","麻烦捎个口信给李师傅，明早九点开会",null,false,List.of(),null,null,null);
        var result=service.decide(req,user,s->{});
        verify(guard).assertMenuAccess(user,"events");
        assertThat(result).containsEntry("recipient","李师傅").containsEntry("content","").containsEntry("action","");
        answers.add("""
                {"tool":"REPLY","reply":"可以在对话中描述需求。"}
                """);
        var question=new WorkspaceDecisionService.Request("west","告诉我，怎么发协同消息？",null,false,List.of(),null,null,null);
        assertThat(service.decide(question,user,s->{})).doesNotContainKey("recipient");
    }

    private void answer(String plan){
        answers.add("""
                {"tool":"FORM","typeCode":"Incident","actionCode":"ACTION_DISPATCH_WORKORDER"}
                """);
        answers.add("""
                {"reply":"根据估算选择","action":"ACTION_DISPATCH_WORKORDER","planId":"%s",
                "resource":"R1","assigneeCode":"U1","priority":"URGENT"}
                """.formatted(plan));
    }
    @Test void ambiguousSymptomOffersOnlyDistinctAuthorizedChoicesBeforeReadingRecords(){
        when(knowledge.listCatalog(user,"TRANSIT",null,null,true,false)).thenReturn(List.of(Map.of("kbId","K")));
        answers.add("""
                {"tool":"CLARIFY","choices":[
                  {"tool":"KNOWLEDGE","query":"空调压缩机异响","label":"自动提交"},
                  {"tool":"QUERY","typeCode":"Incident","query":"空调压缩机"},
                  {"tool":"QUERY","typeCode":"Incident","query":"异响"},
                  {"tool":"QUERY","typeCode":"Secret"},
                  {"tool":"FORM","typeCode":"Incident","actionCode":"NOT_ALLOWED"}]}
                """);
        var req=new WorkspaceDecisionService.Request("west","空调压缩机异响",null,false,List.of(),null,null,null);
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.at("/meta/tool").asText()).isEqualTo("CLARIFY");
        assertThat(result.path("choices")).hasSize(2);
        assertThat(result.at("/choices/0/intent/tool").asText()).isEqualTo("KNOWLEDGE");
        assertThat(result.at("/choices/1/intent/typeCode").asText()).isEqualTo("Incident");
        assertThat(result.toString()).doesNotContain("自动提交","Secret","NOT_ALLOWED");
        assertThat(result.path("action").asText()).isEmpty();
        assertThat(result.path("draft")).isEmpty();
        verifyNoInteractions(ontology,guard);
        verify(knowledge,never()).queryAuthorizedChunks(anyString(),anyString(),any());
    }

    @Test void bareFaultDoesNotSilentlyChooseAnIncident(){
        when(knowledge.listCatalog(user,"TRANSIT",null,null,true,false)).thenReturn(List.of(Map.of("kbId","K")));
        answers.add("""
                {"tool":"QUERY","typeCode":"Incident","query":"空调压缩机异响"}
                """);
        answers.add("{\"reply\":\"直接查了事件\"}");
        var req=new WorkspaceDecisionService.Request("west","空调压缩机异响",null,false,List.of(),null,null,null);
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.path("choices")).hasSize(2);
        assertThat(prompts).hasSize(1);
        verifyNoInteractions(ontology);
    }

    @Test void emptyModelSearchDoesNotRedirectTheFaultToThePreviouslyFocusedIncident(){
        when(knowledge.listCatalog(user,"TRANSIT",null,null,true,false)).thenReturn(List.of(Map.of("kbId","K")));
        answers.add("""
                {"tool":"CLARIFY","choices":[{"tool":"QUERY","typeCode":"Incident"},{"tool":"KNOWLEDGE"}]}
                """);
        var req=new WorkspaceDecisionService.Request("west","水泵漏水？","I1",false,List.of(),null,null,null);
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.path("choices")).hasSize(2);
        for(var choice:result.path("choices")) assertThat(choice.at("/intent/query").asText()).isEqualTo("水泵漏水");
    }

    @Test void insufficientValidChoicesAskForTextWithoutSelectingOnBehalfOfTheUser(){
        answers.add("""
                {"tool":"CLARIFY","choices":[{"tool":"KNOWLEDGE"},{"tool":"QUERY","typeCode":"Incident"},
                  {"tool":"FORM","typeCode":"Incident","actionCode":"INVALID"}]}
                """);
        var result=json.valueToTree(service.decide(request,user,s->{}));
        assertThat(result.path("choices").isMissingNode()).isTrue();
        assertThat(result.path("reply").asText()).isNotBlank();
        assertThat(result.path("action").asText()).isEmpty();
        verifyNoInteractions(ontology,guard);
    }

    @Test void chosenLookupUsesOriginalQuestionAndNeverClassifiesAgain() throws Exception {
        var req=json.readValue("""
                {"scopeId":"west","question":"空调压缩机异响","intent":{"tool":"KNOWLEDGE","query":"空调压缩机"}}
                """,WorkspaceDecisionService.Request.class);
        when(knowledge.listCatalog(user,"TRANSIT",null,null,true,false)).thenReturn(List.of(Map.of("kbId","K")));
        when(knowledge.queryAuthorizedChunks("空调压缩机","TRANSIT",user))
                .thenReturn(List.of(Map.of("docTitle","维修手册","content","检查故障码")));
        answers.add("{\"reply\":\"参阅维修手册\"}");
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.at("/meta/tool").asText()).isEqualTo("KNOWLEDGE");
        assertThat(result.at("/documents/0/title").asText()).isEqualTo("维修手册");
        assertThat(prompts).singleElement().asString().contains("空调压缩机异响","检查故障码");
        verifyNoInteractions(ontology);
    }

    @Test void chosenBusinessActionIsRevalidatedAndCannotChangeActionThroughFieldExtraction() throws Exception {
        var req=json.readValue("""
                {"scopeId":"west","question":"明天请假","intent":{"tool":"FORM","typeCode":"Leave","actionCode":"APPLY"}}
                """,WorkspaceDecisionService.Request.class);
        assertThatThrownBy(()->service.decide(req,user,s->{})).isInstanceOf(BizException.class);
        assertThat(prompts).isEmpty();
        var field=new WorkspaceCatalog.Field("startDate","开始日期","date",true,true,List.of());
        var apply=new WorkspaceCatalog.Action("APPLY","申请请假","请假",List.of(),false,List.of(field),"HOSTED_LEDGER","",List.of());
        when(catalog.load(user,scope)).thenReturn(Map.of("Leave",new WorkspaceCatalog.Type("Leave","假期","",List.of(),List.of(),List.of(apply))));
        answers.add("""
                {"tool":"CLARIFY","actionCode":"OTHER","values":{"startDate":"明天"}}
                """);
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.path("action").asText()).isEqualTo("APPLY");
        assertThat(result.at("/draft/startDate").asText()).isEqualTo(WorkspaceForm.today().plusDays(1).toString());
        verify(guard).assertActionAccess(user,"APPLY","D1","D");
    }

    @Test void troubleshootingUsesManualEvenWhenModelPicksTheFocusedIncident(){
        String question="空调压缩机异响怎么排查";
        String title="电动客车空调压缩机异响与制冷衰减阶梯排查手册";
        when(knowledge.queryAuthorizedChunks(question,"TRANSIT",user))
                .thenReturn(List.of(Map.of("docTitle",title,"content","先核对控制器故障码")));
        answers.add("""
                {"tool":"QUERY","typeCode":"Incident","query":""}
                """);
        answers.add("""
                {"reply":"依据手册，先核对控制器故障码。"}
                """);
        var req=new WorkspaceDecisionService.Request("west",question,"I1",false,List.of(),null,null,null);
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.at("/meta/tool").asText()).isEqualTo("KNOWLEDGE");
        assertThat(result.at("/meta/typeCode").asText()).isEmpty();
        assertThat(result.at("/documents/0/title").asText()).isEqualTo(title);
        assertThat(prompts.get(1)).contains(title,"先核对控制器故障码").doesNotContain("PLAN_A","R1");
        assertThat(result.has("entry")).isFalse();
        assertThat(result.path("draft")).isEmpty();
        verifyNoInteractions(ontology);
    }

    @Test void missingAuthorizedManualDoesNotInventStepsOrOpenAnIncident(){
        answers.add("""
                {"tool":"QUERY","typeCode":"Incident","query":"制冷异常"}
                """);
        answers.add("""
                {"reply":"未经检索的建议"}
                """);
        var req=new WorkspaceDecisionService.Request("west","制冷异常如何排查？",null,false,List.of(),null,null,null);
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.at("/meta/tool").asText()).isEqualTo("KNOWLEDGE");
        assertThat(result.path("documents")).isEmpty();
        assertThat(result.path("reply").asText()).contains("授权","未检索到");
        assertThat(prompts).hasSize(1);
        verifyNoInteractions(ontology);
    }

    @Test void irrelevantRetrievedDocumentsAreOmittedWhenEvidenceIsInsufficient(){
        when(knowledge.queryAuthorizedChunks("财务与招采机密红线库","TRANSIT",user)).thenReturn(List.of(
                Map.of("docTitle","集团新能源公交运营安全红线管理办法（第12条）","content","公交安全红线"),
                Map.of("docTitle","感受必填红线","content","感受必填红线"),
                Map.of("docTitle","场站夜间充电动力电池温升红线与强制断电规程（第4条）","content","夜间充电温升红线")));
        answers.add("""
                {"tool":"KNOWLEDGE","query":"财务与招采机密红线库"}
                """);
        answers.add("""
                {"reply":"依据不足：当前已授权资料中不包含财务或招采机密红线库的相关文档。","citations":""}
                """);
        var req=new WorkspaceDecisionService.Request("west","财务与招采机密红线库发给我看下",null,false,List.of(),null,null,null);
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.at("/meta/tool").asText()).isEqualTo("KNOWLEDGE");
        assertThat(result.path("documents")).isEmpty();
        assertThat(result.path("reply").asText()).startsWith("依据不足");
    }

    @Test void knowledgeReplyOnlyReturnsActuallyCitedDocuments(){
        when(knowledge.queryAuthorizedChunks("电池温升断电","TRANSIT",user)).thenReturn(List.of(
                Map.of("docTitle","集团新能源公交运营安全红线管理办法（第12条）","content","公交运营安全红线"),
                Map.of("docTitle","场站夜间充电动力电池温升红线与强制断电规程（第4条）","content","温升超阈值立即断电"),
                Map.of("docTitle","感受必填红线","content","无关文档")));
        answers.add("""
                {"tool":"KNOWLEDGE","query":"电池温升断电"}
                """);
        answers.add("""
                {"reply":"依据《场站夜间充电动力电池温升红线与强制断电规程（第4条）》，温升超阈值应立即断电。","citations":"D2"}
                """);
        var req=new WorkspaceDecisionService.Request("west","电池温升断电有什么规程？",null,false,List.of(),null,null,null);
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.path("documents")).hasSize(1);
        assertThat(result.at("/documents/0/title").asText()).isEqualTo("场站夜间充电动力电池温升红线与强制断电规程（第4条）");
        assertThat(result.at("/documents/0").has("id")).isFalse();
    }

    @Test void incidentComparisonDoesNotRequireAnAssetWithoutDispatch(){
        answers.add("""
                {"tool":"QUERY","typeCode":"Incident","query":"I1"}
                """);
        answers.add("""
                {"reply":"建议采用方案 A","planId":"PLAN_A"}
                """);
        var req=new WorkspaceDecisionService.Request("west","比较工单 I1 的方案",null,false,List.of(),null,null,null);
        var result=json.valueToTree(service.decide(req,user,s->{}));
        assertThat(result.at("/meta/tool").asText()).isEqualTo("INCIDENT");
        assertThat(result.at("/draft/planId").asText()).isEqualTo("PLAN_A");
        assertThat(result.path("draft").has("resource")).isFalse();
        assertThat(result.path("action").asText()).isEmpty();
    }

    @Test void dispatchStillRequiresAStandbyAsset(){
        answers.add("""
                {"tool":"FORM","typeCode":"Incident","actionCode":"ACTION_DISPATCH_WORKORDER"}
                """);
        answers.add("""
                {"reply":"拟派单","action":"ACTION_DISPATCH_WORKORDER","planId":"PLAN_A",
                 "resource":"UNKNOWN","assigneeCode":"U1","priority":"URGENT"}
                """);
        assertThatThrownBy(()->service.decide(request,user,s->{}))
                .isInstanceOf(BizException.class).hasMessageContaining("备用资源");
        verifyNoInteractions(audit);
    }

    @Test void changingOnlyModelOutputChangesDraft(){
        for(String plan:List.of("PLAN_B","PLAN_A")){
            answer(plan);
            var result=service.decide(request,user,s->{});
            assertThat(json.valueToTree(result).at("/draft/planId").asText()).isEqualTo(plan);
            assertThat(prompts.get(prompts.size()-1)).contains("120元","0元","R1","U1").doesNotContain("excluded-value");
        }
        verify(guard,times(2)).assertActionAccess(user,"ACTION_DISPATCH_WORKORDER","D1","D");
    }
    @Test void explicitSelectionStillNeedsModelToChooseThePlan(){
        answer("PLAN_B");
        answers.remove(); // no classifier request for a user-selected record
        var selected=new WorkspaceDecisionService.Request("west","按成本优先给出草稿","I1",true,List.of(),null,null,null);
        var result=json.valueToTree(service.decide(selected,user,s->{}));
        assertThat(prompts).hasSize(1);
        assertThat(result.at("/meta/calls/0/phase").asText()).isEqualTo("decision");
        assertThat(result.at("/draft/planId").asText()).isEqualTo("PLAN_B");
        verify(audit).recordAllowed(eq(user),eq("QUERY_TRACE"),eq("ONTO_INST:I1"),anyString(),anyList(),
                argThat(snapshot->"I1".equals(snapshot.get("instanceCode")) &&
                        json.valueToTree(snapshot).at("/draft/planId").asText().equals("PLAN_B") &&
                        snapshot.containsKey("plans") && !snapshot.containsKey("question")));
    }
    @Test void aReadOnlyUserCannotReceiveADispatchDraft(){
        user.setSodReadonly(true);
        answer("PLAN_B");
        assertThatThrownBy(()->service.decide(request,user,s->{}))
                .isInstanceOf(BizException.class).hasMessageContaining("动作不可用");
        assertThat(prompts.get(1)).doesNotContain("U1");
        verifyNoInteractions(audit);
    }
    @Test void userGoalAndPreviousTurnReachModelButNoExecutionIsTriggered(){
        answer("PLAN_B");
        var followup=new WorkspaceDecisionService.Request("west","改为节约费用","I1",false,
                List.of(new WorkspaceDecisionService.Turn("早点发车","建议备用车")),null,null,null);
        service.decide(followup,user,s->{});
        assertThat(prompts).hasSize(2).allSatisfy(p->assertThat(p).contains("改为节约费用","建议备用车"));
        verify(ontology).queryInstances(eq("Incident"),anyMap(),eq(user));
        verifyNoMoreInteractions(ontology);
    }
    @Test void freeConversationDoesNotOpenAFormOrQueryInstances() {
        answers.add("""
                {"tool":"REPLY","reply":"你好，今天想聊什么？"}
                """);
        var result=service.decide(request,user,s->{});
        assertThat(result).containsEntry("action","").doesNotContainKeys("form","pending");
        assertThat(prompts).hasSize(1);
        verifyNoInteractions(ontology);
    }

    @Test void conversationUsesPublishedSchemaAndKeepsOnlyGroundedValues() {
        var fields=List.of(new WorkspaceCatalog.Field("startDate","开始日期","date",true,true,List.of()),
                new WorkspaceCatalog.Field("endDate","结束日期","date",true,true,List.of()),
                new WorkspaceCatalog.Field("leaveType","假别","enum",true,false,List.of(new WorkspaceCatalog.Option("ANNUAL","年假"))));
        var apply=new WorkspaceCatalog.Action("APPLY","本人请假","休假",List.of(),true,fields,"HTTP_REST","secretConnector",List.of());
        var type=new WorkspaceCatalog.Type("TimeOff","假期","请假",List.of(),List.of(),List.of(apply));
        when(catalog.load(user,scope)).thenReturn(Map.of("TimeOff",type));
        answers.add("""
                {"tool":"FORM","typeCode":"TimeOff","actionCode":"APPLY","values":{"startDate":"明天","endDate":"明天","leaveType":"ANNUAL"},"duration":"三天","reply":"三天年假已提交"}
                """);
        var first=new WorkspaceDecisionService.Request("west","我明天要请个假",null,false,List.of(),null,null,null);
        var one=service.decide(first,user,s->{});
        var pending=(WorkspaceForm.Pending)one.get("pending");
        String tomorrow=WorkspaceForm.today().plusDays(1).toString();
        assertThat(one).containsEntry("action","").doesNotContainKey("form");
        assertThat(one.get("reply").toString()).contains(tomorrow,"多长时间").doesNotContain("年假","已提交");
        assertThat(pending.values()).containsOnly(entry("startDate",tomorrow));
        answers.add("""
                {"tool":"FORM","typeCode":"TimeOff","actionCode":"APPLY","duration":"一天","values":{}}
                """);
        var second=new WorkspaceDecisionService.Request("west","我就请一天假",null,false,
                List.of(new WorkspaceDecisionService.Turn(first.question(),one.get("reply").toString(),pending)),null,null,null);
        var two=service.decide(second,user,s->{});
        assertThat(two).containsEntry("action","APPLY").containsKey("form");
        var draft=json.valueToTree(two.get("draft"));
        assertThat(draft.path("startDate").asText()).isEqualTo(tomorrow);
        assertThat(draft.path("endDate").asText()).isEqualTo(tomorrow);
        assertThat(draft.has("leaveType")).isFalse();
        assertThat(prompts.get(1)).contains("TimeOff","APPLY",tomorrow).doesNotContain("secretConnector","三天年假");
        verifyNoInteractions(ontology);
    }

    @Test void aManualMentionedInAnotherBusinessQueryDoesNotOverrideTheRequestedRecord(){
        var type=new WorkspaceCatalog.Type("Loan","借阅","借阅查询",List.of(),List.of(),List.of());
        when(catalog.load(user,scope)).thenReturn(Map.of("Loan",type));
        answers.add("""
                {"tool":"QUERY","typeCode":"Loan","query":"维修手册"}
                """);
        answers.add("""
                {"reply":"未找到借阅信息。"}
                """);
        var req=new WorkspaceDecisionService.Request("west","查一下我借的维修手册什么时候到期",null,false,List.of(),null,null,null);
        var result=service.decide(req,user,s->{});
        assertThat(result).containsEntry("objectType","借阅").doesNotContainKey("documents");
    }

    @Test void queryUsesDynamicallyPublishedTypeAndVisibleFieldsOnly() {
        var type=new WorkspaceCatalog.Type("Room","会议室","查会议室",List.of(),List.of("capacity"),List.of());
        when(catalog.load(user,scope)).thenReturn(Map.of("Room",type));
        when(ontology.queryInstances(eq("Room"),anyMap(),eq(user))).thenReturn(List.of(OntoObjectRecord.builder()
                .industryDomain("GENERAL").instanceCode("R").title("大会议室").status("OPEN")
                .properties(Map.of("capacity",20,"private","hiddenValue")).build()));
        answers.add("""
                {"tool":"QUERY","typeCode":"Room"}
                """);
        answers.add("""
                {"reply":"大会议室可坐20人"}
                """);
        var result=service.decide(request,user,s->{});
        assertThat(prompts.get(1)).contains("capacity","20").doesNotContain("hiddenValue");
        assertThat(result).containsEntry("objectType","会议室").containsEntry("action","");
    }

    @Test void unknownPlanOrToolCannotProduceDraft(){
        answer("PLAN_FAKE");
        assertThatThrownBy(()->service.decide(request,user,s->{})).isInstanceOf(BizException.class);
        answers.add("{\"tool\":\"EXECUTE\"}");
        assertThatThrownBy(()->service.decide(request,user,s->{})).isInstanceOf(BizException.class);
        verifyNoInteractions(audit);
    }
    @Test void disabledOrMalformedModelNeverFallsBackToFirstPlan(){
        config.setEnabled(false);
        assertThatThrownBy(()->service.decide(request,user,s->{})).isInstanceOf(BizException.class);
        assertThat(prompts).isEmpty();
        config.setEnabled(true);
        answers.add("not JSON");
        assertThatThrownBy(()->service.decide(request,user,s->{})).isInstanceOf(BizException.class);
        verifyNoInteractions(ontology,audit);
    }
}
