package com.baize.extraction;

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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 萃取工作台端到端集成测试：验证多模态文件上传、音频读取、公司大模型五合一萃取（图元本体 + Action 表单 + 沙盘 + SpEL 规则）、影响面扫描与草稿清理。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ExtractionWorkbenchIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void uploadMaterialAndExtractWithCompanyLlmLifecycle() throws Exception {
        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"Baize@2026\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = readData(adminLogin).get("token").asText();

        String draftCode = null;
        try {
            // 1. 上传真实文档素材
            MockMultipartFile docFile = new MockMultipartFile(
                    "file",
                    "park_elevator_rule.txt",
                    "text/plain",
                    ("园区电梯应急处置规程第3条：客梯发生困人告警且响应时间超过10分钟未到场时，必须强制通知维保总包并派发二级应急救援工单。"
                            + "\n表结构：elevator_alarm(elevator_code, building_name, trapped_count, wait_minutes, fault_code)")
                            .getBytes(StandardCharsets.UTF_8)
            );
            MvcResult docUpload = mockMvc.perform(multipart("/api/extraction/upload-material")
                            .file(docFile)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.category").value("DOCUMENT"))
                    .andReturn();
            JsonNode docMat = readData(docUpload);
            assertThat(docMat.get("extractedText").asText()).contains("客梯发生困人告警");

            // 2. 上传真实录音素材并校验受权读取接口
            MockMultipartFile wavFile = new MockMultipartFile(
                    "file", "elevator_interview.wav", "audio/wav", minimalWav()
            );
            MvcResult audioUpload = mockMvc.perform(multipart("/api/extraction/upload-material")
                            .file(wavFile)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.category").value("AUDIO"))
                    .andReturn();
            JsonNode audioMat = readData(audioUpload);
            String audioId = audioMat.get("materialId").asText();

            mockMvc.perform(get("/api/extraction/materials/" + audioId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("audio/wav")));

            // 3. 调用公司大模型执行五合一萃取（图元本体 + 关系 + Action 表单 + 规章 + 沙盘）
            Map<String, Object> extractBody = new LinkedHashMap<>();
            extractBody.put("industryDomain", "PARK");
            extractBody.put("model", "deep");
            extractBody.put("freeText", "一线物业主管口述：园区A座客梯经常在高峰期报门锁异常，需要快速派维保工程师并对比方案A（10分钟内驻场维保直派）与方案B（转外部应急救援队）。");
            extractBody.put("materials", List.of(
                    Map.of(
                            "materialId", docMat.get("materialId").asText(),
                            "fileName", docMat.get("fileName").asText(),
                            "category", "DOCUMENT",
                            "extension", "txt",
                            "sizeBytes", docMat.get("sizeBytes").asLong(),
                            "extractedText", docMat.get("extractedText").asText()
                    ),
                    Map.of(
                            "materialId", audioId,
                            "fileName", audioMat.get("fileName").asText(),
                            "category", "AUDIO",
                            "extension", "wav",
                            "sizeBytes", audioMat.get("sizeBytes").asLong(),
                            "transcript", "发生困人告警必须优先派驻场持证维保工，严禁无证保安自行撬门。"
                    )
            ));

            MvcResult extractRes = mockMvc.perform(post("/api/extraction/extract")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(extractBody)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.draftCode").isNotEmpty())
                    .andReturn();

            JsonNode created = readData(extractRes);
            draftCode = created.get("draftCode").asText();
            JsonNode payload = created.get("draftPayload");

            System.out.println("[ExtractionTest] llmUsed=" + created.get("llmUsed").asBoolean()
                    + ", model=" + created.get("model").asText()
                    + ", elapsedMs=" + created.get("elapsedMs").asLong()
                    + ", tokens=" + created.path("totalTokens").asInt());

            assertThat(created.get("llmUsed").asBoolean()).isTrue();
            assertThat(payload.path("objectTypes").isArray()).isTrue();
            assertThat(payload.path("objectTypes").size()).isGreaterThanOrEqualTo(1);
            assertThat(payload.path("actions").isArray()).isTrue();
            assertThat(payload.path("actions").size()).isGreaterThanOrEqualTo(1);
            assertThat(payload.path("actions").get(0).path("formSchema").path("fields").size()).isGreaterThanOrEqualTo(1);
            assertThat(payload.path("simulation").path("strategyConfig").path("plans").size()).isGreaterThanOrEqualTo(2);
            assertThat(payload.path("rule").path("spelExpression").asText()).isNotBlank();

            // 4. SpEL 影响面真扫描
            mockMvc.perform(post("/api/extraction/drafts/" + draftCode + "/impact-scan")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.scannedOpenTickets").isNumber());
        } finally {
            if (draftCode != null) {
                mockMvc.perform(delete("/api/extraction/drafts/" + draftCode)
                                .header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk());
            }
        }
    }

    @Test
    void streamExtractionEmitsStageReasoningContentAndDoneEvents() throws Exception {
        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"Baize@2026\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = readData(adminLogin).get("token").asText();

        String streamDraftCode = null;
        try {
            Map<String, Object> body = Map.of(
                    "industryDomain", "PARK",
                    "model", "deep",
                    "freeText", "充电桩枪头温度达到75度必须强制锁枪停运并派维修单，对比方案A切换同站健康备用桩与方案B降功率等待巡检。"
            );
            MvcResult sseResult = mockMvc.perform(post("/api/extraction/extract-stream")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("text/event-stream")))
                    .andReturn();

            String sseText = sseResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(sseText).contains("event: stage");
            assertThat(sseText).contains("event: reasoning");
            assertThat(sseText).contains("event: content");
            assertThat(sseText).contains("event: done");

            // 提取 done 事件中的 draftCode 以便测试后清理
            int doneIdx = sseText.lastIndexOf("event: done");
            String doneSection = sseText.substring(doneIdx);
            int dataIdx = doneSection.indexOf("data:");
            String doneJson = doneSection.substring(dataIdx + 5).trim().split("\n")[0];
            JsonNode doneNode = objectMapper.readTree(doneJson);
            streamDraftCode = doneNode.path("draftCode").asText();
            assertThat(doneNode.path("llmUsed").asBoolean()).isTrue();
            assertThat(doneNode.path("reasoningContent").asText()).isNotBlank();
            System.out.println("[ExtractionStreamTest] draftCode=" + streamDraftCode
                    + ", reasoningLen=" + doneNode.path("reasoningContent").asText().length()
                    + ", elapsedMs=" + doneNode.path("elapsedMs").asLong());
        } finally {
            if (streamDraftCode != null && !streamDraftCode.isBlank()) {
                mockMvc.perform(delete("/api/extraction/drafts/" + streamDraftCode)
                                .header("Authorization", "Bearer " + token))
                        .andExpect(status().isOk());
            }
        }
    }

    @Test
    void selectivePublishShouldOnlyPersistCheckedItems() throws Exception {
        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"Baize@2026\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String token = readData(adminLogin).get("token").asText();

        String draftCode = "DRAFT-SEL-TEST99";
        String keptType = "SelKeptEntity99";
        String skippedType = "SelSkipEntity99";
        String keptAction = "ACTION_SEL_KEEP_99";
        String skippedRule = "RULE-SEL-SKIP-99";
        String skippedSim = "SIM_SEL_SKIP_99";

        try {
            String draftPayloadJson = """
                    {
                      "draftTitle": "选择性发布测试草稿",
                      "objectTypes": [
                        {"typeCode": "SelKeptEntity99", "typeName": "保留本体", "industryDomain": "PARK", "adapterMode": "HOSTED_LEDGER", "fieldSchema": [{"key": "code", "label": "编号", "type": "string", "required": true}]},
                        {"typeCode": "SelSkipEntity99", "typeName": "忽略本体", "industryDomain": "PARK", "adapterMode": "HOSTED_LEDGER", "fieldSchema": [{"key": "code", "label": "编号", "type": "string", "required": true}]}
                      ],
                      "actions": [
                        {"actionCode": "ACTION_SEL_KEEP_99", "actionName": "保留表单", "targetObjectType": "SelKeptEntity99", "adapterMode": "HOSTED_LEDGER", "formSchema": {"fields": [{"name": "code", "label": "编号", "type": "string", "required": true}]}}
                      ],
                      "rule": {
                        "ruleCode": "RULE-SEL-SKIP-99",
                        "ruleName": "不发布规章",
                        "spelExpression": "#incident.severity == 'HIGH'"
                      },
                      "simulation": {
                        "simCode": "SIM_SEL_SKIP_99",
                        "simName": "不发布沙盘",
                        "industryDomain": "PARK",
                        "strategyConfig": {"simCode": "SIM_SEL_SKIP_99", "plans": [{"planId": "PLAN_A", "title": "A"}]}
                      }
                    }
                    """;
            jdbcTemplate.update(
                    """
                    INSERT INTO extraction_draft (draft_code, draft_title, industry_domain, source_materials, draft_payload, impact_scan_result, status, created_by)
                    VALUES (?, '选择性发布测试草稿', 'PARK', '[]'::jsonb, ?::jsonb, '{}'::jsonb, 'DRAFT', 'EMP_ZHAO')
                    ON CONFLICT (draft_code) DO UPDATE SET draft_payload = EXCLUDED.draft_payload, status = 'DRAFT'
                    """,
                    draftCode, draftPayloadJson
            );

            // 1. 全部取消勾选时应拒绝发布 (400)
            mockMvc.perform(post("/api/extraction/drafts/" + draftCode + "/publish")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "objectTypeCodes": [],
                                      "linkCodes": [],
                                      "actionCodes": [],
                                      "includeRule": false,
                                      "includeSimulation": false,
                                      "includeHostedInstances": false
                                    }
                                    """))
                    .andExpect(status().isBadRequest());

            // 2. 仅勾选 SelKeptEntity99 + ACTION_SEL_KEEP_99，跳过另一个本体、规章和沙盘
            mockMvc.perform(post("/api/extraction/drafts/" + draftCode + "/publish")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "objectTypeCodes": ["SelKeptEntity99"],
                                      "linkCodes": [],
                                      "actionCodes": ["ACTION_SEL_KEEP_99"],
                                      "includeRule": false,
                                      "includeSimulation": false,
                                      "includeHostedInstances": false
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.publishedTypes").value(1))
                    .andExpect(jsonPath("$.data.publishedActions").value(1))
                    .andExpect(jsonPath("$.data.publishedRules").value(0))
                    .andExpect(jsonPath("$.data.publishedSims").value(0));

            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM onto_object_type WHERE type_code = ?", Long.class, keptType)).isEqualTo(1L);
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM onto_object_type WHERE type_code = ?", Long.class, skippedType)).isEqualTo(0L);
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM action_definition WHERE action_code = ?", Long.class, keptAction)).isEqualTo(1L);
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rule_definition WHERE rule_code = ?", Long.class, skippedRule)).isEqualTo(0L);
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM simulation_strategy WHERE sim_code = ?", Long.class, skippedSim)).isEqualTo(0L);
        } finally {
            jdbcTemplate.update("DELETE FROM extraction_draft WHERE draft_code = ?", draftCode);
            jdbcTemplate.update("DELETE FROM action_definition WHERE action_code = ?", keptAction);
            jdbcTemplate.update("DELETE FROM onto_object_type WHERE type_code IN (?, ?)", keptType, skippedType);
            jdbcTemplate.update("DELETE FROM rule_definition WHERE rule_code = ?", skippedRule);
            jdbcTemplate.update("DELETE FROM simulation_strategy WHERE sim_code = ?", skippedSim);
        }
    }

    private JsonNode readData(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(root.path("success").asBoolean()).isTrue();
        return root.path("data");
    }

    private byte[] minimalWav() {
        int sampleRate = 8000;
        int byteRate = sampleRate * 2;
        int dataSize = byteRate;
        ByteBuffer buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN);
        buf.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(36 + dataSize);
        buf.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        buf.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(16);
        buf.putShort((short) 1);
        buf.putShort((short) 1);
        buf.putInt(sampleRate);
        buf.putInt(byteRate);
        buf.putShort((short) 2);
        buf.putShort((short) 16);
        buf.put("data".getBytes(StandardCharsets.US_ASCII));
        buf.putInt(dataSize);
        return buf.array();
    }
}
