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
    private final ModelRegistry registry;
    private volatile HttpClient sharedHttpClient;

    private HttpClient buildHttpClient() {
        HttpClient client = sharedHttpClient;
        if (client == null) {
            synchronized (this) {
                client = sharedHttpClient;
                if (client == null) {
                    client = HttpClient.newBuilder()
                            .version(HttpClient.Version.HTTP_1_1)
                            .connectTimeout(Duration.ofSeconds(Math.min(25, Math.max(10, properties.getTimeoutSeconds()))))
                            .build();
                    sharedHttpClient = client;
                }
            }
        }
        return client;
    }

    private <T> HttpResponse<T> sendWithConnectRetry(
            HttpRequest request,
            HttpResponse.BodyHandler<T> bodyHandler
    ) throws Exception {
        try {
            return buildHttpClient().send(request, bodyHandler);
        } catch (java.net.http.HttpConnectTimeoutException | java.net.ConnectException firstEx) {
            log.warn("[Baize LLM] Transient connect failure ({}), retrying once...", firstEx.getMessage());
            return buildHttpClient().send(request, bodyHandler);
        }
    }

    public ModelRegistry.Target resolve(String selection) {
        return registry.resolve(selection);
    }

    private void applyOptions(Map<String,Object> payload, ModelRegistry.Target target) {
        payload.put("model",target.modelId());
        if(!target.effort().isBlank())payload.put("reasoning_effort",target.effort());
        else payload.remove("reasoning_effort");
        // Some reasoning endpoints reject arbitrary sampling parameters.
        if(!target.effort().isBlank() || target.baseUrl().startsWith("https://api.kimi.com/"))payload.remove("temperature");
    }

    private static String gatewayError(int status,String body){
        return "HTTP "+status+(body.contains("content_filter")?" content_filter":"");
    }

    public LlmResponse chatSimple(String model, String userPrompt) {
        List<Map<String, String>> messages = List.of(Map.of("role", "user", "content", userPrompt));
        return chatMessages(model, messages, null, null);
    }

    public LlmResponse chatForExtraction(String preferredModel, String systemPrompt, String userPrompt) {

        List<Map<String, String>> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        messages.add(Map.of("role", "user", "content", userPrompt));
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("response_format", Map.of("type", "json_object"));
        return chatMessages(preferredModel, messages, 16384, 0.15, extra);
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
        var target=registry.resolve(preferredModel);
        if(target.key().isBlank())return LlmResponse.unavailable("模型未配置");
        registry.checkDestination(target);
        String targetModel=target.name();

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
            payload.put("max_tokens", 16384);
            payload.put("temperature", 0.15);
            payload.put("stream", true);
            applyOptions(payload,target);
            payload.put("response_format", Map.of("type", "json_object"));

            String bodyJson = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(target.baseUrl() + "/chat/completions"))
                    .header("Authorization", "Bearer " + target.key())
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .timeout(Duration.ofSeconds(Math.max(120, properties.getTimeoutSeconds())))
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<Stream<String>> response = sendWithConnectRetry(request, HttpResponse.BodyHandlers.ofLines());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String errBody;
                try (Stream<String> lines = response.body()) {
                    errBody = lines.limit(20).reduce("", (a, b) -> a + b);
                }
                long elapsedMs = System.currentTimeMillis() - start;
                log.warn("[Baize LLM Stream] HTTP {}", response.statusCode());
                return LlmResponse.error(targetModel, elapsedMs, gatewayError(response.statusCode(),errBody));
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
            log.warn("[Baize LLM Stream] exception ({}ms): {}", elapsedMs, e.getClass().getSimpleName());
            return LlmResponse.error(targetModel,elapsedMs,e instanceof java.net.http.HttpTimeoutException?"timed out":"模型服务连接或响应异常");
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
        return chatMessages(registry.resolve(model), messages, maxTokens, temperature, extraParams, properties.getTimeoutSeconds());
    }

    public LlmResponse chatForDecision(ModelRegistry.Target target, String prompt) {
        var messages = List.of(Map.of("role", "user", "content", prompt));
        return chatMessages(target, messages, null, null, Map.of("response_format", Map.of("type", "json_object")),
                properties.getDecisionTimeoutSeconds());
    }

    private LlmResponse chatMessages(ModelRegistry.Target target, List<Map<String, String>> messages,
                                     Integer maxTokens, Double temperature,
                                     Map<String, Object> extraParams, int timeoutSeconds) {
        if(target.key().isBlank())return LlmResponse.unavailable("模型未配置");
        registry.checkDestination(target);
        String targetModel=target.name();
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
            applyOptions(payload,target);

            String bodyJson = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(target.baseUrl() + "/chat/completions"))
                    .header("Authorization", "Bearer " + target.key())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = sendWithConnectRetry(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long elapsedMs = System.currentTimeMillis() - start;

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("[Baize LLM] HTTP {}", response.statusCode());
                return LlmResponse.error(targetModel, elapsedMs, gatewayError(response.statusCode(),response.body()));
            }

            JsonNode root = objectMapper.readTree(response.body());
            JsonNode msgNode = root.path("choices").path(0).path("message");
            String content = msgNode.path("content").asText("");
            String reasoning = msgNode.path("reasoning_content").asText("");
            int totalTokens = root.path("usage").path("total_tokens").asInt(0);

            return new LlmResponse(true, targetModel, content, reasoning, totalTokens, elapsedMs, null);
        } catch (Exception e) {
            long elapsedMs = System.currentTimeMillis() - start;
            log.warn("[Baize LLM] Chat completions exception ({}ms): {}", elapsedMs, e.getClass().getSimpleName());
            return LlmResponse.error(targetModel,elapsedMs,e instanceof java.net.http.HttpTimeoutException?"timed out":"模型服务连接或响应异常");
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
