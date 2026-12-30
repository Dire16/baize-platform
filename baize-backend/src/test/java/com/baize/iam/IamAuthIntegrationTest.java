package com.baize.iam;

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

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 端到端集成测试：验证真实账号密码登录、演示模式一键切换、
 * 部门树 CRUD + 子树 ABAC 展开、自定义角色 CRUD、用户全生命周期管理与禁用立即失效。
 */
@SpringBootTest(properties="baize.security.demo-quick-switch-enabled=true")
@AutoConfigureMockMvc
class IamAuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private com.baize.security.UserOrgRepository users;

    @Test
    @org.springframework.transaction.annotation.Transactional
    void onlyValidFutureTemporaryGrantsExtendDepotScope() throws Exception {
        var now=java.time.Instant.now();
        assertFalse(com.baize.security.TemporaryGrant.active(now.toString(), now));
        for (String expiry : java.util.List.of("", "not-a-date", "2099-06-01T00:00:00", now.minusSeconds(60).toString(),
                now.plusSeconds(3600).atOffset(java.time.ZoneOffset.ofHours(8)).toString())) {
            var grant=new java.util.HashMap<String,String>();
            grant.put("depotId","DEPOT_EAST");
            if (!expiry.isEmpty()) grant.put("expiresAt",expiry);
            jdbcTemplate.update("UPDATE sys_perm_policy SET temp_grants=?::jsonb WHERE user_code='EMP_ZHANG'",
                    objectMapper.writeValueAsString(java.util.List.of(grant)));
            var depots=users.findByUserCode("EMP_ZHANG").orElseThrow().getAllowedDepotIds();
            assertTrue(depots.contains("DEPOT_WEST"));
            assertEquals(expiry.endsWith("+08:00"),depots.contains("DEPOT_EAST"));
        }
    }

    @Test
    void fullAuthAndDepartmentRoleUserLifecycle() throws Exception {
        String testDept = "DEPOT_TEST_IAM_99";
        String testRole = "ROLE_TEST_IAM_99";
        String testUser = "EMP_TEST_IAM_99";
        String testUsername = "iam.test99";

        try {
            // 1. 公开配置接口返回演示快捷切换开启
            mockMvc.perform(get("/api/auth/config"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.demoQuickSwitchEnabled").value(true));

            // 2. 错误密码拒绝登录
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"admin\",\"password\":\"WrongPass123\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

            // 3. 正确账号密码登录管理员账号
            MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"admin\",\"password\":\"Baize@2026\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.user.userCode").value("EMP_ZHAO"))
                    .andExpect(jsonPath("$.data.user.allowedMenus[?(@=='iam')]").isNotEmpty())
                    .andReturn();

            String adminToken = readData(adminLogin).get("token").asText();
            assertNotNull(adminToken);

            // 4. 演示模式快捷切换仍然完整可用
            MvcResult switchRes = mockMvc.perform(post("/api/auth/switch-role")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"userCode\":\"EMP_ZHANG\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.user.userCode").value("EMP_ZHANG"))
                    .andReturn();
            String zhangToken = readData(switchRes).get("token").asText();

            // 5. 普通一线调度员访问 /api/iam/users 被四维权限守卫拦截，但可读公共字典 /options
            mockMvc.perform(get("/api/iam/users").header("Authorization", "Bearer " + zhangToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("PERM_MENU_DENIED"));

            mockMvc.perform(get("/api/iam/roles/options").header("Authorization", "Bearer " + zhangToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").isNumber());

            mockMvc.perform(get("/api/iam/departments/options").header("Authorization", "Bearer " + zhangToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.labelMap.DEPOT_WEST").value("公交城西场站"));

            // 6. 管理员新建下级部门（挂在 COMP_BUS_1 公交运营一公司下）
            mockMvc.perform(post("/api/iam/departments")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "deptCode": "DEPOT_TEST_IAM_99",
                                      "deptName": "公交测试九九场站",
                                      "parentCode": "COMP_BUS_1",
                                      "deptType": "DEPOT",
                                      "leaderName": "测试站长",
                                      "sortOrder": 99
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.ancestors").value("GRP_ROOT,COMP_BUS_1"));

            // 7. 管理员新建自定义角色
            mockMvc.perform(post("/api/iam/roles")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "roleCode": "ROLE_TEST_IAM_99",
                                      "roleName": "测试场站巡检员",
                                      "roleCategory": "CUSTOM",
                                      "description": "集成测试自定义角色",
                                      "defaultMenus": ["workspace", "events"],
                                      "defaultDatasources": ["DS_HOSTED_BUS"],
                                      "defaultRowScopeMode": "DEPOT",
                                      "defaultKbIds": ["KB_BUS_SAFE"],
                                      "defaultActions": ["ACTION_PHOTO_LEDGER"],
                                      "sodReadonly": false
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.roleCode").value(testRole));

            // 8. 管理员新建用户，绑定自定义角色 + 授权父单位 COMP_BUS_1（验证部门子树自动向下覆盖）
            mockMvc.perform(post("/api/iam/users")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "userCode": "EMP_TEST_IAM_99",
                                      "username": "iam.test99",
                                      "displayName": "测试九九",
                                      "password": "TestPass@99",
                                      "deptCode": "DEPOT_TEST_IAM_99",
                                      "jobTitle": "巡检专员",
                                      "roleCodes": ["ROLE_TEST_IAM_99"],
                                      "allowedDepotIds": ["COMP_BUS_1"],
                                      "inheritRolePolicy": true,
                                      "isDemoPreset": false
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.companyName").value("公交运营一公司"))
                    .andExpect(jsonPath("$.data.depotName").value("公交测试九九场站"));

            // 9. 使用新建账号密码登录，验证角色权限继承 + COMP_BUS_1 子树自动展开包含 DEPOT_WEST 与 DEPOT_TEST_IAM_99
            MvcResult newUserLogin = mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"iam.test99\",\"password\":\"TestPass@99\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.user.roleCode").value(testRole))
                    .andExpect(jsonPath("$.data.user.allowedDepotIds[?(@=='DEPOT_WEST')]").isNotEmpty())
                    .andExpect(jsonPath("$.data.user.allowedDepotIds[?(@=='DEPOT_TEST_IAM_99')]").isNotEmpty())
                    .andReturn();
            String newUserToken = readData(newUserLogin).get("token").asText();

            // 10. 禁用该账号后，既有 JWT 立即失效（401），再次密码登录被拒绝（403）
            mockMvc.perform(put("/api/iam/users/" + testUser + "/status")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"DISABLED\"}"))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + newUserToken))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"iam.test99\",\"password\":\"TestPass@99\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

            // 11. 删除测试用户 -> 删除测试角色 -> 删除测试部门
            mockMvc.perform(delete("/api/iam/users/" + testUser).header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
            mockMvc.perform(delete("/api/iam/roles/" + testRole).header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
            mockMvc.perform(delete("/api/iam/departments/" + testDept).header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
        } finally {
            // 兜底清理测试数据与测试产生的审计日志，保持演示库干净
            jdbcTemplate.update("DELETE FROM sys_user_org WHERE user_code = ?", testUser);
            jdbcTemplate.update("DELETE FROM sys_role WHERE role_code = ?", testRole);
            jdbcTemplate.update("DELETE FROM sys_department WHERE dept_code = ?", testDept);
            jdbcTemplate.update("DELETE FROM audit_event_log WHERE target_resource LIKE '%TEST_IAM_99%'");
        }
    }

    private JsonNode readData(MvcResult res) throws Exception {
        JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString());
        return root.get("data");
    }
}
