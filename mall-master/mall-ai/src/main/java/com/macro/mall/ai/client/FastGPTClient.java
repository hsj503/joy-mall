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
import java.util.HashMap;
import java.util.Map;

/**
 * FastGPT 知识库检索客户端。
 *
 * <p>mock-mode=true 时返回带 [MOCK] 标记的 JSON，不发起真实 HTTP 请求；
 * 用户提供 api-key/app-id 后把 ai.provider.mock-mode 改为 false 即切换真实调用。</p>
 */
@Component
public class FastGPTClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(FastGPTClient.class);
    private static final String MOCK_SEARCH_RESULT =
            "{\"data\":[{\"text\":\"[MOCK] FastGPT knowledge hit\",\"score\":0.8}],\"provider\":\"fastgpt\"}";

    private final WebClient webClient;
    private final AiProperties properties;

    public FastGPTClient(@Qualifier("aiWebClient") WebClient webClient, AiProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    /**
     * 知识库检索，返回原始 JSON 字符串。
     *
     * @param query     检索问题
     * @param datasetId 知识库 ID，可为空（使用 FastGPT 应用默认知识库）
     * @return FastGPT 原始响应 JSON
     */
    public String knowledgeSearch(String query, String datasetId) {
        if (isMockMode()) {
            return MOCK_SEARCH_RESULT;
        }
        Map<String, Object> body = new HashMap<>();
        body.put("datasetId", datasetId == null ? properties.getFastgpt().getAppId() : datasetId);
        body.put("query", query);
        body.put("limit", 5);
        try {
            String response = webClient.post()
                    .uri(properties.getFastgpt().getBaseUrl() + "/dataset/search")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getFastgpt().getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofMillis(properties.getFastgpt().getTimeoutMs()))
                    .block();
            if (response == null || response.isEmpty()) {
                throw new IllegalStateException("FastGPT 知识库检索返回空响应");
            }
            return response;
        } catch (Exception e) {
            LOGGER.error("FastGPT 知识库检索失败 apiPath=/dataset/search", e);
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
        if (properties.getFastgpt().getApiKey() == null || properties.getFastgpt().getApiKey().isEmpty()) {
            return false;
        }
        try {
            String response = webClient.get()
                    .uri(properties.getFastgpt().getBaseUrl() + "/dataset/list")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getFastgpt().getApiKey())
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofMillis(Math.min(3000L, properties.getFastgpt().getTimeoutMs())))
                    .block();
            return response != null && !response.isEmpty();
        } catch (Exception e) {
            LOGGER.warn("FastGPT 健康检查失败", e);
            return false;
        }
    }

    public boolean isMockMode() {
        return properties.getProvider().isMockMode();
    }
}
