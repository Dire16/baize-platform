package com.baize.knowledge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 知识库与强制规章制度模块端到端集成测试：
 * 1. 验证 V8 初始化的 8 大业务知识库、丰富切片与 8 条 SpEL 强制规章；
 * 2. 验证 KB-ACL 越权拦截（场站调度员探查机密财务库触发 403 KB_BUSINESS_AUTH_DENIED）；
 * 3. 验证知识库 CRUD、角色 KB-ACL 双向同步、文档切片 CRUD 与文本文件上传切分导入；
 * 4. 验证强制规章 CRUD、SpEL 沙箱安全拦截、#user 注入试算、影响面扫描与 AI 路由试算。
 */
@SpringBootTest
@AutoConfigureMockMvc
class KnowledgeAndRulesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldVerifySeedDataKbAclAndFullLifecycle() throws Exception {
        String testKbId = "KB_TEST_E2E_99";
        String testRuleCode = "RULE-TEST-E2E-99";
        String testChunkCode = "KB-CHUNK-E2E-99";

        try {
            // 登录超级管理员（赵工）与场站调度员（张调度）
            String adminToken = loginAndGetToken("admin", "Baize@2026");
            String zhangToken = loginAndGetToken("zhang", "Baize@2026");

            // 1. 验证 V8 初始化的知识库与规章数据
            mockMvc.perform(get("/api/kb/catalog")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()", greaterThanOrEqualTo(8)))
                    .andExpect(jsonPath("$.data[*].kbId", hasItems(
                            "KB_BUS_SAFE", "KB_OA_HR", "KB_MAINT_SOP", "KB_WATER_OPS",
                            "KB_FIN_SECRET", "KB_ENERGY_CHARGE", "KB_SAFETY_EMERG", "KB_PARK_FACILITY"
                    )));

            mockMvc.perform(get("/api/rules")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()", greaterThanOrEqualTo(8)))
                    .andExpect(jsonPath("$.data[*].ruleCode", hasItems(
                            "RULE-SAFE-01", "RULE-OA-03", "RULE-WATER-07", "RULE-CHG-01", "RULE-EMG-05"
                    )));

            // 2. 验证张调度探查机密财务库触发 403 KB_BUSINESS_AUTH_DENIED 红牌拦截
            mockMvc.perform(get("/api/kb/search")
                            .param("kbId", "KB_FIN_SECRET")
                            .header("Authorization", "Bearer " + zhangToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("KB_BUSINESS_AUTH_DENIED"));

            // 3. 验证张调度执行 AI 路由试算：命中授权库，同时将机密库安全拦截且不泄漏正文
            mockMvc.perform(post("/api/kb/route-test")
                            .header("Authorization", "Bearer " + zhangToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"query\": \"大额招采标底50万元查询\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.blockedKbs[*].kbId", hasItem("KB_FIN_SECRET")))
                    .andExpect(jsonPath("$.data.blockedKbs[0].matchedChunks").isEmpty());

            // 4. 新建知识库并同步授权给 DEPOT_DISPATCHER
            mockMvc.perform(post("/api/kb/spaces")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "kbId": "KB_TEST_E2E_99",
                                      "kbName": "集成测试安全规程库",
                                      "industryDomain": "PARK",
                                      "docType": "RULES",
                                      "securityLevel": "INTERNAL",
                                      "ownerDeptCode": "GROUP_HQ",
                                      "sceneDescription": "适用场景：集成测试专用安全红线校验",
                                      "tags": ["测试红线", "园区安全"],
                                      "authorizedRoleCodes": ["DEPOT_DISPATCHER"]
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.kbId").value(testKbId))
                    .andExpect(jsonPath("$.data.authorizedRoleCodes", hasItem("DEPOT_DISPATCHER")));

            // 5. 张调度应立即获得该新库检索权限（无需重新登录，JwtAuthFilter 实时合成）
            mockMvc.perform(get("/api/kb/search")
                            .param("kbId", testKbId)
                            .header("Authorization", "Bearer " + zhangToken))
                    .andExpect(status().isOk());

            // 6. 新增文档切片 + 文件上传自动切分导入
            mockMvc.perform(post("/api/kb/spaces/" + testKbId + "/chunks")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "chunkCode": "KB-CHUNK-E2E-99",
                                      "docTitle": "测试配电房温升限制条款",
                                      "docRefNo": "测字〔2026〕99号",
                                      "content": "配电室接头温度严禁超过 70℃。",
                                      "tags": ["红外测温"]
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.chunkCode").value(testChunkCode));

            MockMultipartFile mdFile = new MockMultipartFile(
                    "file",
                    "test_policy.md",
                    "text/markdown",
                    "第一条 测试总则\n本规程适用于园区机电设备日常巡检。\n\n第二条 红外测温红线\n配电母排接头温度严禁超过 70℃。".getBytes(StandardCharsets.UTF_8)
            );
            mockMvc.perform(multipart("/api/kb/spaces/" + testKbId + "/upload")
                            .file(mdFile)
                            .param("docRefNo", "测字〔2026〕100号")
                            .param("autoSplit", "true")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.importedCount", greaterThanOrEqualTo(1)));

            // 7. 新建强制规章 + 非法反射 SpEL 沙箱拦截校验 + 在线试算（含 #user 注入）+ 影响面扫描
            mockMvc.perform(post("/api/rules")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "ruleCode": "RULE-TEST-E2E-99",
                                      "ruleName": "非法注入测试",
                                      "kbId": "KB_TEST_E2E_99",
                                      "docRefNo": "测字〔2026〕99号",
                                      "originalText": "测试恶意表达式拦截",
                                      "spelExpression": "T(java.lang.Runtime).getRuntime().exec('calc')",
                                      "violationMessage": "不应通过"
                                    }
                                    """))
                    .andExpect(status().isBadRequest());

            mockMvc.perform(post("/api/rules")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "ruleCode": "RULE-TEST-E2E-99",
                                      "ruleName": "配电接头超温 70℃ 强制停机",
                                      "kbId": "KB_TEST_E2E_99",
                                      "docRefNo": "测字〔2026〕99号",
                                      "originalText": "配电室接头温度严禁超过 70℃。",
                                      "spelExpression": "#form.jointTempC != null && #form.jointTempC > 70 && #user.depotId != null",
                                      "enforcementLevel": "HARD_BLOCK",
                                      "boundActionCode": "ACTION_DISPATCH_WORKORDER",
                                      "violationMessage": "触发红线 [RULE-TEST-E2E-99]：接头超温！"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.ruleCode").value(testRuleCode));

            mockMvc.perform(post("/api/rules/validate-spel")
                            .header("Authorization", "Bearer " + zhangToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "spelExpression": "#form.jointTempC > 70 && #user.depotId == 'DEPOT_WEST'",
                                      "samplePayload": {"jointTempC": 78}
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.valid").value(true))
                    .andExpect(jsonPath("$.data.triggered").value(true));

            mockMvc.perform(post("/api/rules/impact-scan")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"spelExpression\": \"#incident.pressureMpa != null && #incident.pressureMpa < 0.28\", \"industryDomain\": \"WATER\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.valid").value(true))
                    .andExpect(jsonPath("$.data.hitCount", greaterThanOrEqualTo(1)));

            // 8. 存在生效规章时删除知识库应返回 409 CONFLICT
            mockMvc.perform(delete("/api/kb/spaces/" + testKbId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isConflict());

            // 9. 删除规章后可正常删除知识库（同时自动清理角色 KB-ACL 授权）
            mockMvc.perform(delete("/api/rules/" + testRuleCode)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.deleted").value(true));

            mockMvc.perform(delete("/api/kb/spaces/" + testKbId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.deleted").value(true));
        } finally {
            jdbcTemplate.update("DELETE FROM rule_definition WHERE rule_code = ?", testRuleCode);
            jdbcTemplate.update("DELETE FROM kb_document_chunk WHERE kb_id = ?", testKbId);
            jdbcTemplate.update("DELETE FROM kb_space WHERE kb_id = ?", testKbId);
            jdbcTemplate.update(
                    "UPDATE sys_role SET default_kb_ids = default_kb_ids - ? WHERE default_kb_ids::text LIKE ?",
                    testKbId, "%" + testKbId + "%"
            );
            jdbcTemplate.update(
                    "DELETE FROM audit_event_log WHERE target_resource IN (?, ?, ?)",
                    "KB:" + testKbId, "RULE:" + testRuleCode, "KB_CHUNK:" + testChunkCode
            );
        }
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        return data.get("token").asText();
    }
}
