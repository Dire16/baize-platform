package com.baize.extraction;

import com.baize.common.BizException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;

class SurveyFieldsTest {
    private final ObjectMapper json=new ObjectMapper();
    private Map<String,Object> draft(String fields) throws Exception {
        return json.readValue("""
                {"actions":[{"actionCode":"ACTION_COLLECT","actionName":"填报","adapterMode":"HOSTED_LEDGER",
                "formSchema":{"fields":[%s]}}]}
                """.formatted(fields),new TypeReference<>(){});
    }

    @ParameterizedTest
    @ValueSource(strings={"我只要一个框","仅留 1 个多行文本框","问卷只问一道题","就给我１个输入框","员工只填一项","只保留单个填写栏","只收集联系方式","只需要一个填写项"})
    void soleAnswer(String text) {
        assertThat(FormRequirements.read(text).count()).isOne();
    }

    @Test void unrelatedNumbersAreNotCounts(){
        for(String text:new String[]{"发给一个部门的11个人","第一题是单选","遇到一个问题，工单字段缺失","表单字段有哪些","不要一个框，要两个框","二十一个字段","问卷11道题"})
            assertThat(FormRequirements.read(text).count()).isNotEqualTo(1);
        assertThat(FormRequirements.read("二十一个字段").count()).isEqualTo(21);
        assertThat(FormRequirements.read("问卷11道题").count()).isEqualTo(11);
        assertThat(FormRequirements.read("不要一个框，要两个框").count()).isEqualTo(2);
    }

    @Test void singleAnswerDoesNotAskForMetadata() throws Exception {
        Map<String,Object> payload=json.readValue("""
                {"actions":[{"actionCode":"ACTION_TEST","adapterMode":"HOSTED_LEDGER","formSchema":{
                  "autoFields":["targetCode","surveyWeek"],"fields":[
                  {"name":"targetCode","label":"问卷编号"},
                  {"name":"surveyWeek","label":"用餐周次"},
                  {"name":"feeling","label":"本周饭菜感受","type":"string","required":true}
                ]}}]}
                """,new TypeReference<>(){});
        SurveyFields.normalize(payload,FormRequirements.read("食堂问卷只需要一个输入框，让员工写一下本周饭菜感受"),json);
        var form=json.valueToTree(payload).at("/actions/0/formSchema");
        assertThat(form.path("fields")).hasSize(1);
        assertThat(form.at("/fields/0/name").asText()).isEqualTo("feeling");
        assertThat(form.at("/fields/0/type").asText()).isEqualTo("textarea");
        assertThat(form.path("autoFields").toString()).contains("surveyWeek","targetCode");
    }

    @Test void retainAskedQuestionsAndOrderEvenWhenTheyLookLikeMetadata() throws Exception {
        var payload=draft("""
            {"name":"extra","label":"评分"},
            {"name":"targetCode","label":"设备编号"},
            {"name":"surveyWeek","label":"周次"}
            """);
        var req=FormRequirements.read("设备调查表只收集周次和设备编号");
        SurveyFields.normalize(payload,req,json);
        var form=json.valueToTree(payload).at("/actions/0/formSchema");
        assertThat(form.path("fields")).hasSize(2);
        assertThat(form.at("/fields/0/name").asText()).isEqualTo("surveyWeek");
        assertThat(form.at("/fields/1/name").asText()).isEqualTo("targetCode");
        assertThat(form.has("autoFields")).isFalse();
    }

    @Test void preserveAnEntireQuestionWithPunctuation() throws Exception {
        var req=FormRequirements.read("就一个框，问题是“你对课程、讲师和时间安排有什么建议？”");
        assertThat(req.labels()).containsExactly("你对课程、讲师和时间安排有什么建议？");
        var wrong=draft("""
            {"name":"score","label":"评分"}
            """);
        assertThatThrownBy(()->SurveyFields.normalize(wrong,req,json)).isInstanceOf(BizException.class);
    }

    @Test void preserveChoiceWhenOneQuestionWasRequested() throws Exception {
        var payload=draft("""
            {"name":"confirm","label":"是否参加","type":"enum","options":["是","否"]}
            """);
        SurveyFields.normalize(payload,FormRequirements.read("问卷只要一道题：是否参加"),json);
        assertThat(json.valueToTree(payload).at("/actions/0/formSchema/fields/0/options")).hasSize(2);
    }

    @Test void distinguishFieldListsFromSingleLineAndChoiceControls() throws Exception {
        var req=FormRequirements.read("只要一个单行输入框，输入自己最想学的技能");
        var payload=draft("""
            {"name":"skill","label":"自己最想学的技能","type":"textarea"}
            """);
        SurveyFields.normalize(payload,req,json);
        assertThat(json.valueToTree(payload).at("/actions/0/formSchema/fields/0/type").asText()).isEqualTo("text");
        assertThat(FormRequirements.read("只问一个问题：你愿意参加吗？").labels()).containsExactly("你愿意参加吗？");
        assertThat(FormRequirements.read("两个字段，分别是姓名和部门").labels()).containsExactly("姓名","部门");
        assertThat(FormRequirements.read("只要一个下拉选择框").textBox()).isFalse();
        assertThat(FormRequirements.read("只填一项").labels()).isEmpty();
        assertThat(FormRequirements.read("注意事项：每部门指定一位负责人").constrained()).isFalse();
        assertThatThrownBy(()->FormRequirements.read("我只要三个字段：姓名、部门")).isInstanceOf(BizException.class);
    }

    @Test void rejectMissingExcessDuplicateOrUnusableFields() throws Exception {
        var req=FormRequirements.read("请生成两个字段");
        for(String fields:new String[]{"", "{\"name\":\"a\",\"label\":\"甲\"}",
                "{\"name\":\"a\",\"label\":\"甲\"},{\"name\":\"b\",\"label\":\"乙\"},{\"name\":\"c\",\"label\":\"丙\"}",
                "{\"name\":\"a\",\"label\":\"甲\"},{\"name\":\"a\",\"label\":\"乙\"}",
                "{\"name\":\"applicantCode\",\"label\":\"甲\"},{\"name\":\"b\",\"label\":\"乙\"}",
                "{\"name\":\"a\",\"label\":\"甲\"},{\"name\":\"b\",\"label\":\"乙\",\"type\":\"unsupported\"}"}) {
            var payload=draft(fields);
            assertThatThrownBy(()->SurveyFields.normalize(payload,req,json)).isInstanceOf(BizException.class);
        }
    }

    @Test void rejectObsoleteRulesAndUnsupportedAutomaticValues() throws Exception {
        for(String expr:new String[]{"#form.score < 1","#form['score'] == null","#incident.severity == 'HIGH'"}){
            var payload=draft("""
                {"name":"note","label":"建议"}
                """);
            payload.put("rule",Map.of("boundActionCode","ACTION_COLLECT","spelExpression",expr));
            assertThatThrownBy(()->SurveyFields.normalize(payload,FormRequirements.read("只问建议"),json))
                    .isInstanceOf(BizException.class).hasMessageContaining("规则");
        }
        var bad=json.readTree("""
            {"actions":[{"actionCode":"A","adapterMode":"HOSTED_LEDGER","formSchema":{
            "collectionOnly":true,"fields":[{"name":"x","label":"意见"}],"autoFields":["department"]}}]}
            """);
        assertThatThrownBy(()->SurveyFields.verify(bad,FormRequirements.read("一个框"),json))
                .isInstanceOf(BizException.class).hasMessageContaining("自动填写");
    }
}
