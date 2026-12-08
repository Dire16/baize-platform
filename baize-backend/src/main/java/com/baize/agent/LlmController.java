package com.baize.agent;

import com.baize.common.ApiResponse;
import com.baize.security.UserContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 大模型提供方状态与连通性探针接口。
 */
@RestController
@RequestMapping("/api/agent/llm")
@RequiredArgsConstructor
public class LlmController {

    private final LlmProperties llmProperties;
    private final OpenAiCompatibleLlmClient llmClient;

    @GetMapping("/status")
    public ApiResponse<Map<String, Object>> status() {
        UserContextHolder.require();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", llmProperties.isEnabled());
        data.put("configured", llmProperties.isConfigured());
        data.put("baseUrl", llmProperties.normalizedBaseUrl());
        data.put("fastModel", llmProperties.getFastModel());
        data.put("deepModel", llmProperties.getDeepModel());
        data.put("offlineFallback", llmProperties.isOfflineFallback());
        data.put("availableModels", llmProperties.isConfigured() ? llmClient.listModels() : List.of());
        return ApiResponse.ok(data);
    }

    @PostMapping("/ping")
    public ApiResponse<Map<String, Object>> ping(@RequestBody(required = false) Map<String, String> body) {
        UserContextHolder.require();
        String model = body != null ? body.getOrDefault("model", llmProperties.getFastModel()) : llmProperties.getFastModel();
        String prompt = body != null ? body.getOrDefault("prompt", "你好") : "你好";

        OpenAiCompatibleLlmClient.LlmResponse resp = llmClient.chatSimple(model, prompt);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", resp.success());
        result.put("model", resp.model());
        result.put("reply", resp.content());
        result.put("elapsedMs", resp.elapsedMs());
        result.put("totalTokens", resp.totalTokens());
        result.put("error", resp.errorMessage());
        return ApiResponse.ok(result);
    }
}
