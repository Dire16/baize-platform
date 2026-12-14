package com.baize.ontology;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 端到端集成测试：验证行业域配置 CRUD、按系统角色筛选元本体、以及动态表单与沙盘策略的新增/删除。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SystemDomainAndStudioIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void defaultConfigurationRequiresPasswordLogin() throws Exception {
        mockMvc.perform(get("/api/auth/config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.demoQuickSwitchEnabled").value(false));
        mockMvc.perform(get("/api/auth/preset-roles")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
        mockMvc.perform(post("/api/auth/switch-role").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userCode\":\"EMP_ZHAO\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DEMO_SWITCH_DISABLED"));
    }

    @Test
    void industryDomainAndStudioCreateLifecycle() throws Exception {
        String testDomain = "ENERGY_TEST_99";
        String testAction = "ACTION_TEST_FORM_99";
        String testSim = "SIM_TEST_PLAN_99";

        try {
            MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"admin\",\"password\":\"Baize@2026\"}"))
                    .andExpect(status().isOk())
                    .andReturn();
            String adminToken = readData(adminLogin).get("token").asText();

            // 1. 行业域公共字典返回内置域
            mockMvc.perform(get("/api/iam/domains/options")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.labelMap.GENERAL").value("全集团通用"))
                    .andExpect(jsonPath("$.data.labelMap.TRANSIT").value("公交运营"))
                    .andExpect(jsonPath("$.data.labelMap.WATER").value("水务泵站"));

            // 2. 新建、更新、删除自定义行业域
            mockMvc.perform(post("/api/iam/domains")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "domainCode": "ENERGY_TEST_99",
                                      "domainName": "新能源充电站",
                                      "description": "集成测试行业域",
                                      "sortOrder": 88
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.domainCode").value(testDomain))
                    .andExpect(jsonPath("$.data.domainName").value("新能源充电站"));

            mockMvc.perform(put("/api/iam/domains/" + testDomain)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "domainName": "综合能源微网",
                                      "description": "已更新说明",
                                      "sortOrder": 66,
                                      "status": "ACTIVE"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.domainName").value("综合能源微网"));

            // 3. 按系统角色查询元本体
            mockMvc.perform(get("/api/ontology/types")
                            .param("roleCode", "DEPOT_DISPATCHER")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").isArray());

            // 4. 动态表单新增与重复校验
            mockMvc.perform(post("/api/ontology/schemas")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "actionCode": "ACTION_TEST_FORM_99",
                                      "actionName": "创建充电桩巡检单",
                                      "targetObjectType": "Incident",
                                      "adapterMode": "HOSTED_LEDGER",
                                      "sceneDescription": "用于新能源场站充电桩故障巡检",
                                      "triggerIntents": ["充电桩报修", "巡检派单"],
                                      "formSchema": {
                                        "fields": [
                                          {"name": "pileCode", "label": "充电桩编号", "required": true}
                                        ]
                                      },
                                      "boundRuleCodes": [],
                                      "processRuleConfig": {"greenChannelEnabled": true},
                                      "sodForbiddenRoles": ["GROUP_SUPERVISOR"]
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.actionCode").value(testAction));

            mockMvc.perform(post("/api/ontology/schemas")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "actionCode": "ACTION_TEST_FORM_99",
                                      "actionName": "重复编码测试",
                                      "targetObjectType": "Incident"
                                    }
                                    """))
                    .andExpect(status().isConflict());

            // 5. 沙盘策略新增与重复校验
            mockMvc.perform(post("/api/ontology/simulations")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "simCode": "SIM_TEST_PLAN_99",
                                      "simName": "充电站过载应急双方案沙盘",
                                      "industryDomain": "ENERGY_TEST_99",
                                      "triggerObjectType": "Incident",
                                      "strategyConfig": {
                                        "simCode": "SIM_TEST_PLAN_99",
                                        "triggerObject": "Incident",
                                        "plans": [
                                          {
                                            "planId": "PLAN_A",
                                            "title": "方案 A：切换备用变压器供电",
                                            "metrics": [{"label": "恢复耗时", "expr": "5", "unit": "分钟"}],
                                            "checkRules": [],
                                            "bindAction": "ACTION_TEST_FORM_99"
                                          }
                                        ]
                                      }
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.simCode").value(testSim));

            // 6. 被沙盘引用的行业域删除应被拦截
            mockMvc.perform(delete("/api/iam/domains/" + testDomain)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isConflict());

            // 7. 删除沙盘与动态表单后，行业域可正常删除
            mockMvc.perform(delete("/api/ontology/simulations/" + testSim)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.deleted").value(true));

            mockMvc.perform(delete("/api/ontology/schemas/" + testAction)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.deleted").value(true));

            mockMvc.perform(delete("/api/iam/domains/" + testDomain)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.deleted").value(true));
        } finally {
            jdbcTemplate.update("DELETE FROM simulation_strategy WHERE sim_code = ?", testSim);
            jdbcTemplate.update("DELETE FROM action_definition WHERE action_code = ?", testAction);
            jdbcTemplate.update("DELETE FROM sys_industry_domain WHERE domain_code = ?", testDomain);
            jdbcTemplate.update("DELETE FROM audit_event_log WHERE target_resource IN (?, ?, ?)",
                    "DOMAIN:" + testDomain, "ACTION_SCHEMA:" + testAction, "SIM:" + testSim);
        }
    }

    private JsonNode readData(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }
}
