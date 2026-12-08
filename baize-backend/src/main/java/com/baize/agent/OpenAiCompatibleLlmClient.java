package com.baize.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/**
 * 统一 OpenAI 兼容 Chat Completions 客户端（适配公司 qsai 网关、DeepSeek、通义千问、内网 vLLM / Ollama）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OpenAiCompatibleLlmClient {

    private final LlmProperties properties;
    private final ObjectMapper objectMapper;

    private HttpClient buildHttpClient() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(15, Math.max(5, properties.getTimeoutSeconds()))))
                .build();
    }

    public List<String> listModels() {
        if (!properties.isConfigured()) {
            return List.of();
        }
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(properties.normalizedBaseUrl() + "/models"))
                    .header("Authorization", "Bearer " + properties.getApiKey())
                    .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                    .GET()
                    .build();

            HttpResponse<String> response = buildHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("[Baize LLM] GET /models failed: status={}, body={}", response.statusCode(), response.body());
                return List.of();
            }
            JsonNode root = objectMapper.readTree(response.body());
            List<String> ids = new ArrayList<>();
            if (root.has("data") && root.get("data").isArray()) {
                for (JsonNode item : root.get("data")) {
                    if (item.has("id")) {
                        ids.add(item.get("id").asText());
                    }
                }
            }
            return ids;
        } catch (Exception e) {
            log.warn("[Baize LLM] Failed to list models: {}", e.getMessage());
            return List.of();
        }
    }

    public LlmResponse chatSimple(String model, String userPrompt) {
        List<Map<String, String>> messages = List.of(Map.of("role", "user", "content", userPrompt));
        return chatMessages(model, messages, null, null);
    }

    public LlmResponse chatFast(String systemPrompt, String userPrompt) {
        return chat(properties.getFastModel(), systemPrompt, userPrompt, 1024, 0.2);
    }

    public LlmResponse chatDeep(String systemPrompt, String userPrompt) {
        return chat(properties.getDeepModel(), systemPrompt, userPrompt, 2048, 0.2);
    }

    public LlmResponse chat(String model, String systemPrompt, String userPrompt, int maxTokens, double temperature) {
        List<Map<String, String>> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        messages.add(Map.of("role", "user", "content", userPrompt));
        return chatMessages(model, messages, maxTokens, temperature);
    }

    public LlmResponse chatMessages(String model, List<Map<String, String>> messages, Integer maxTokens, Double temperature) {
        if (!properties.isConfigured()) {
            return LlmResponse.unavailable("LLM 未配置 API Key，已降级为确定性规则引擎模式");
        }
        String targetModel = (model == null || model.isBlank()) ? properties.getFastModel() : model;
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", targetModel);
            payload.put("messages", messages);
            if (maxTokens != null) {
                payload.put("max_tokens", maxTokens);
            }
            if (temperature != null) {
                payload.put("temperature", temperature);
            }

            String bodyJson = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(properties.normalizedBaseUrl() + "/chat/completions"))
                    .header("Authorization", "Bearer " + properties.getApiKey())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = buildHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long elapsedMs = System.currentTimeMillis() - start;

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("[Baize LLM] Chat completions error: status={}, body={}", response.statusCode(), response.body());
                return LlmResponse.error(targetModel, elapsedMs, "HTTP " + response.statusCode() + ": " + response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());
            JsonNode msgNode = root.path("choices").path(0).path("message");
            String content = msgNode.path("content").asText("");
            String reasoning = msgNode.path("reasoning_content").asText("");
            int totalTokens = root.path("usage").path("total_tokens").asInt(0);

            return new LlmResponse(true, targetModel, content, reasoning, totalTokens, elapsedMs, null);
        } catch (Exception e) {
            long elapsedMs = System.currentTimeMillis() - start;
            log.warn("[Baize LLM] Chat completions exception ({}ms): {}", elapsedMs, e.getMessage());
            return LlmResponse.error(targetModel, elapsedMs, e.getMessage());
        }
    }

    /**
     * 从大模型返回文本中容错提取 JSON 对象（自动剥离 ```json 代码块）。
     */
    public Optional<JsonNode> parseJsonContent(String content) {
        if (content == null || content.isBlank()) {
            return Optional.empty();
        }
        String trimmed = content.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline > 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
            trimmed = trimmed.trim();
        }
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start >= 0 && end > start) {
            trimmed = trimmed.substring(start, end + 1);
        }
        try {
            return Optional.of(objectMapper.readTree(trimmed));
        } catch (Exception e) {
            log.debug("[Baize LLM] JSON parse fallback failed: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public record LlmResponse(
            boolean success,
            String model,
            String content,
            String reasoningContent,
            int totalTokens,
            long elapsedMs,
            String errorMessage
    ) {
        public static LlmResponse unavailable(String reason) {
            return new LlmResponse(false, null, "", "", 0, 0, reason);
        }

        public static LlmResponse error(String model, long elapsedMs, String error) {
            return new LlmResponse(false, model, "", "", 0, elapsedMs, error);
        }
    }
}
