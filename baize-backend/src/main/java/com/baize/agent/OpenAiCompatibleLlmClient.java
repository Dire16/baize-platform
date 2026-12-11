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
import java.util.function.Consumer;
import java.util.stream.Stream;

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
        return chat(properties.getDeepModel(), systemPrompt, userPrompt, 8192, 0.2);
    }

    /**
     * 萃取工作台专用调用：支持在公司网关 deep / fast 模型间切换，启用 json_object 约束与大 max_tokens 防止推理模型截断 JSON。
     */
    public LlmResponse chatForExtraction(String preferredModel, String systemPrompt, String userPrompt) {
        String targetModel = "fast".equalsIgnoreCase(preferredModel)
                ? properties.getFastModel()
                : (preferredModel != null && !preferredModel.isBlank() ? preferredModel.trim() : properties.getDeepModel());
        List<Map<String, String>> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        messages.add(Map.of("role", "user", "content", userPrompt));
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("response_format", Map.of("type", "json_object"));
        extra.put("reasoning_effort", "low");
        return chatMessages(targetModel, messages, 8192, 0.15, extra);
    }

    /**
     * 萃取工作台流式调用（SSE）：实时回调 delta.reasoning_content（思考过程）与 delta.content（结构化 JSON）。
     */
    public LlmResponse chatForExtractionStream(
            String preferredModel,
            String systemPrompt,
            String userPrompt,
            Consumer<String> onReasoningDelta,
            Consumer<String> onContentDelta) {
        if (!properties.isConfigured()) {
            return LlmResponse.unavailable("LLM 未配置 API Key，已降级为确定性规则引擎模式");
        }
        String targetModel = "fast".equalsIgnoreCase(preferredModel)
                ? properties.getFastModel()
                : (preferredModel != null && !preferredModel.isBlank() ? preferredModel.trim() : properties.getDeepModel());
        List<Map<String, String>> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        messages.add(Map.of("role", "user", "content", userPrompt));

        long start = System.currentTimeMillis();
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", targetModel);
            payload.put("messages", messages);
            payload.put("max_tokens", 8192);
            payload.put("temperature", 0.15);
            payload.put("stream", true);
            payload.put("reasoning_effort", "low");
            payload.put("response_format", Map.of("type", "json_object"));

            String bodyJson = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(properties.normalizedBaseUrl() + "/chat/completions"))
                    .header("Authorization", "Bearer " + properties.getApiKey())
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .timeout(Duration.ofSeconds(Math.max(120, properties.getTimeoutSeconds())))
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<Stream<String>> response = buildHttpClient().send(request, HttpResponse.BodyHandlers.ofLines());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String errBody;
                try (Stream<String> lines = response.body()) {
                    errBody = lines.limit(20).reduce("", (a, b) -> a + b);
                }
                long elapsedMs = System.currentTimeMillis() - start;
                log.warn("[Baize LLM Stream] error: status={}, body={}", response.statusCode(), errBody);
                return LlmResponse.error(targetModel, elapsedMs, "HTTP " + response.statusCode() + ": " + errBody);
            }

            StringBuilder reasoningBuf = new StringBuilder();
            StringBuilder contentBuf = new StringBuilder();
            int totalTokens = 0;

            try (Stream<String> lines = response.body()) {
                Iterator<String> it = lines.iterator();
                while (it.hasNext()) {
                    String rawLine = it.next();
                    if (rawLine == null || rawLine.isBlank()) continue;
                    String line = rawLine.trim();
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.isEmpty() || "[DONE]".equals(data)) {
                        if ("[DONE]".equals(data)) break;
                        continue;
                    }
                    try {
                        JsonNode root = objectMapper.readTree(data);
                        if (root.has("usage") && root.get("usage").has("total_tokens")) {
                            int t = root.get("usage").get("total_tokens").asInt(0);
                            if (t > 0) totalTokens = t;
                        }
                        JsonNode delta = root.path("choices").path(0).path("delta");
                        if (!delta.isMissingNode()) {
                            String rChunk = delta.path("reasoning_content").asText("");
                            if (!rChunk.isEmpty()) {
                                reasoningBuf.append(rChunk);
                                if (onReasoningDelta != null) {
                                    onReasoningDelta.accept(rChunk);
                                }
                            }
                            String cChunk = delta.path("content").asText("");
                            if (!cChunk.isEmpty()) {
                                contentBuf.append(cChunk);
                                if (onContentDelta != null) {
                                    onContentDelta.accept(cChunk);
                                }
                            }
                        }
                    } catch (Exception parseEx) {
                        log.debug("[Baize LLM Stream] skip malformed SSE chunk: {}", parseEx.getMessage());
                    }
                }
            }

            long elapsedMs = System.currentTimeMillis() - start;
            if (totalTokens == 0) {
                totalTokens = Math.max(1, (reasoningBuf.length() + contentBuf.length()) / 2);
            }
            return new LlmResponse(true, targetModel, contentBuf.toString(), reasoningBuf.toString(), totalTokens, elapsedMs, null);
        } catch (Exception e) {
            long elapsedMs = System.currentTimeMillis() - start;
            log.warn("[Baize LLM Stream] exception ({}ms): {}", elapsedMs, e.getMessage());
            return LlmResponse.error(targetModel, elapsedMs, e.getMessage());
        }
    }

    public LlmResponse chat(String model, String systemPrompt, String userPrompt, int maxTokens, double temperature) {
        List<Map<String, String>> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        messages.add(Map.of("role", "user", "content", userPrompt));
        return chatMessages(model, messages, maxTokens, temperature, Map.of());
    }

    public LlmResponse chatMessages(String model, List<Map<String, String>> messages, Integer maxTokens, Double temperature) {
        return chatMessages(model, messages, maxTokens, temperature, Map.of());
    }

    public LlmResponse chatMessages(
            String model,
            List<Map<String, String>> messages,
            Integer maxTokens,
            Double temperature,
            Map<String, Object> extraParams) {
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
            if (extraParams != null && !extraParams.isEmpty()) {
                payload.putAll(extraParams);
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
     * 从大模型返回文本中容错提取 JSON 对象（优先提取 ```json 代码块，自动剥离前后说明文字）。
     */
    public Optional<JsonNode> parseJsonContent(String content) {
        if (content == null || content.isBlank()) {
            return Optional.empty();
        }
        String trimmed = content.trim();
        int fenceStart = trimmed.indexOf("```");
        if (fenceStart >= 0) {
            int firstNewline = trimmed.indexOf('\n', fenceStart);
            int fenceEnd = firstNewline > 0 ? trimmed.indexOf("```", firstNewline) : -1;
            if (firstNewline > 0 && fenceEnd > firstNewline) {
                String candidate = trimmed.substring(firstNewline + 1, fenceEnd).trim();
                try {
                    return Optional.of(objectMapper.readTree(candidate));
                } catch (Exception ignored) {
                    // 回退至首尾花括号提取
                }
            }
        }
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start >= 0 && end > start) {
            String candidate = trimmed.substring(start, end + 1);
            try {
                return Optional.of(objectMapper.readTree(candidate));
            } catch (Exception e) {
                log.debug("[Baize LLM] JSON parse fallback failed: {}", e.getMessage());
                return Optional.empty();
            }
        }
        return Optional.empty();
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
