package com.macro.mall.ai.client;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.enums.ProviderEnum;
import com.macro.mall.common.constant.AiErrorCode;
import com.macro.mall.common.exception.ApiException;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 供 AI 网关调用的非流式文本客户端，仅返回模型最终答复。 */
public class ModelClient {
    private static final ObjectReader JSON = new ObjectMapper().reader().with(
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    private final WebClient webClient;
    private final AiProperties properties;

    public ModelClient(WebClient webClient, AiProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    public String complete(String system, String user) {
        AiProperties.Model model = properties.getModel();
        model.validate();
        boolean anthropic = model.getProvider() == ProviderEnum.ANTHROPIC;
        int timeoutMs = Math.max(1, Math.min(8000, properties.getTimeout().getGatewayMs()));
        // 给外层网关留出取消、异常转换与返回的时间，避免两个定时器同时触发。
        int requestMs = timeoutMs - Math.min(250, timeoutMs / 10);
        byte[] raw;
        try {
            raw = webClient.post()
                    .uri(URI.create(model.getBaseUrl() + (anthropic ? "/messages" : "/chat/completions")))
                    .headers(headers -> {
                        if (anthropic) {
                            headers.set("x-api-key", model.getApiKey());
                            headers.set("anthropic-version", "2023-06-01");
                        } else if (StringUtils.hasText(model.getApiKey())) {
                            headers.setBearerAuth(model.getApiKey());
                        }
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .bodyValue(requestBody(model, system, user))
                    .retrieve()
                    .onStatus(status -> status.value() != 200,
                            response -> Mono.just(new ApiException(AiErrorCode.AI_PROVIDER_UNAVAILABLE)))
                    .bodyToMono(byte[].class)
                    .block(Duration.ofMillis(requestMs));
        } catch (RuntimeException ignored) {
            // HTTP 异常可能携带鉴权头或响应正文，禁止将原异常交给网关记录。
            throw new ApiException(AiErrorCode.AI_PROVIDER_UNAVAILABLE);
        }
        if (raw == null || raw.length == 0) {
            throw new ApiException(AiErrorCode.AI_SCHEMA_INVALID);
        }
        try {
            JsonNode response = JSON.readTree(raw);
            if (response == null || !response.isObject() || response.hasNonNull("error")
                    || "error".equals(response.path("type").textValue())) {
                throw new ApiException(AiErrorCode.AI_SCHEMA_INVALID);
            }
            String text = anthropic ? anthropicText(response) : chatText(response);
            String key = model.getApiKey();
            if (!StringUtils.hasText(text) || (StringUtils.hasText(key) && text.contains(key))) {
                throw new ApiException(AiErrorCode.AI_SCHEMA_INVALID);
            }
            return text.strip();
        } catch (IOException ignored) {
            throw new ApiException(AiErrorCode.AI_SCHEMA_INVALID);
        }
    }

    private static Map<String, Object> requestBody(AiProperties.Model model, String system, String user) {
        Map<String, Object> body = new HashMap<>();
        body.put("model", model.getName());
        body.put("stream", false);
        ProviderEnum provider = model.getProvider();
        body.put(provider == ProviderEnum.OPENAI ? "max_completion_tokens" : "max_tokens", model.getMaxTokens());
        Map<String, String> userMessage = Map.of("role", "user", "content", user);
        if (provider == ProviderEnum.ANTHROPIC) {
            body.put("system", system);
            body.put("messages", List.of(userMessage));
        } else {
            body.put("messages", List.of(Map.of("role", "system", "content", system), userMessage));
            if (provider == ProviderEnum.DEEPSEEK) {
                body.put("thinking", Map.of("type", "disabled"));
            }
        }
        return body;
    }

    private static String chatText(JsonNode response) {
        JsonNode choice = response.path("choices").path(0);
        JsonNode message = choice.path("message");
        // 部分兼容服务省略结束标记；明确截断、过滤或要求调用工具时不使用残缺文本。
        if ((choice.hasNonNull("finish_reason") && !"stop".equals(choice.path("finish_reason").textValue()))
                || choice.hasNonNull("error") || message.hasNonNull("refusal") || message.hasNonNull("error")
                || message.hasNonNull("function_call") || !message.path("tool_calls").isEmpty()) {
            throw new ApiException(AiErrorCode.AI_SCHEMA_INVALID);
        }
        JsonNode content = message.path("content");
        return content.isArray() ? textBlocks(content) : content.textValue();
    }

    private static String anthropicText(JsonNode response) {
        String reason = response.path("stop_reason").asText();
        if (response.hasNonNull("stop_reason") && !"end_turn".equals(reason) && !"stop_sequence".equals(reason)) {
            throw new ApiException(AiErrorCode.AI_SCHEMA_INVALID);
        }
        return textBlocks(response.path("content"));
    }

    private static String textBlocks(JsonNode blocks) {
        if (!blocks.isArray()) {
            throw new ApiException(AiErrorCode.AI_SCHEMA_INVALID);
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode block : blocks) {
            String type = block.path("type").asText();
            if ("thinking".equals(type) || "redacted_thinking".equals(type)) {
                continue;
            }
            if (!"text".equals(type) || !block.path("text").isTextual()) {
                throw new ApiException(AiErrorCode.AI_SCHEMA_INVALID);
            }
            text.append(block.path("text").textValue());
        }
        return text.toString();
    }
}
