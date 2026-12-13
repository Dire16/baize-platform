package com.baize.agent;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * OpenAI 兼容大模型网关配置（支持 fast / deep 双模型路由与离线确定性兜底）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "baize.llm")
public class LlmProperties {

    private boolean enabled = true;
    private String baseUrl = "https://qsai.qzbigdata.com/v1";
    private String apiKey = "";
    private String fastModel = "fast";
    private String deepModel = "deep";
    private int timeoutSeconds = 120;
    private int decisionTimeoutSeconds = 120;
    private boolean offlineFallback = true;

    public boolean isConfigured() {
        return enabled && baseUrl != null && !baseUrl.isBlank() && apiKey != null && !apiKey.isBlank();
    }

    public String normalizedBaseUrl() {
        if (baseUrl == null) {
            return "";
        }
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}
