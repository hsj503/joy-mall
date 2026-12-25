package com.macro.mall.ai.client;

import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.common.constant.AiErrorCode;
import com.macro.mall.common.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Dify HTTP 客户端：封装 workflow / chat-messages / health 调用。
 *
 * <p>mock-mode=true 时返回带 [MOCK] 标记的结构化 JSON，不发起真实 HTTP 请求，
 * 但同样经过网关的超时、降级与日志链路；用户填入 api-key/app-id 后将
 * ai.provider.mock-mode 改为 false 即切换为真实调用。</p>
 */
@Component
public class DifyClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(DifyClient.class);
    private static final String MOCK_WORKFLOW_RESULT =
            "{\"data\":{\"outputs\":{\"answer\":\"[MOCK] Dify copy generated\",\"text\":\"[MOCK] Dify copy generated\"}}}";

    private final WebClient webClient;
    private final AiProperties properties;

    public DifyClient(@Qualifier("aiWebClient") WebClient webClient, AiProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    /**
     * 调用 Dify workflow（blocking 模式），返回原始 JSON 字符串。
     *
     * @param query     用户输入
     * @param variables 额外 inputs 变量，可为空
     * @return Dify 原始响应 JSON
     */
    public String workflow(String query, Object variables) {
        if (isMockMode()) {
            return MOCK_WORKFLOW_RESULT;
        }
        Map<String, Object> body = new HashMap<>();
        body.put("inputs", variables == null ? Collections.singletonMap("query", query) : variables);
        body.put("response_mode", "blocking");
        body.put("user", properties.getDify().getAppId().isEmpty() ? "mall" : properties.getDify().getAppId());
        try {
            String response = webClient.post()
                    .uri(properties.getDify().getBaseUrl() + "/workflows/run")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getDify().getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofMillis(properties.getDify().getTimeoutMs()))
                    .block();
            if (response == null || response.isEmpty()) {
                throw new IllegalStateException("Dify workflow 返回空响应");
            }
            return response;
        } catch (Exception e) {
            LOGGER.error("Dify workflow 调用失败 apiPath=/workflows/run", e);
            throw new ApiException(AiErrorCode.AI_PROVIDER_UNAVAILABLE);
        }
    }

    /**
     * 调用 Dify chat-messages（blocking 模式），返回原始 JSON 字符串。
     *
     * @param query 用户输入
     * @param user  用户标识
     * @return Dify 原始响应 JSON
     */
    public String chatMessages(String query, String user) {
        if (isMockMode()) {
            return MOCK_WORKFLOW_RESULT;
        }
        Map<String, Object> body = new HashMap<>();
        body.put("inputs", Collections.emptyMap());
        body.put("query", query);
        body.put("user", user == null || user.isEmpty() ? "mall" : user);
        body.put("response_mode", "blocking");
        try {
            String response = webClient.post()
                    .uri(properties.getDify().getBaseUrl() + "/chat-messages")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getDify().getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofMillis(properties.getDify().getTimeoutMs()))
                    .block();
            if (response == null || response.isEmpty()) {
                throw new IllegalStateException("Dify chat-messages 返回空响应");
            }
            return response;
        } catch (Exception e) {
            LOGGER.error("Dify chat-messages 调用失败 apiPath=/chat-messages", e);
            throw new ApiException(AiErrorCode.AI_PROVIDER_UNAVAILABLE);
        }
    }

    /**
     * Provider 连通性检查；mock-mode 下直接返回 true。
     */
    public boolean health() {
        if (isMockMode()) {
            return true;
        }
        if (properties.getDify().getApiKey() == null || properties.getDify().getApiKey().isEmpty()) {
            return false;
        }
        try {
            String response = webClient.get()
                    .uri(properties.getDify().getBaseUrl() + "/parameters")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getDify().getApiKey())
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofMillis(Math.min(3000L, properties.getDify().getTimeoutMs())))
                    .block();
            return response != null && !response.isEmpty();
        } catch (Exception e) {
            LOGGER.warn("Dify 健康检查失败", e);
            return false;
        }
    }

    public boolean isMockMode() {
        return properties.getProvider().isMockMode();
    }
}
