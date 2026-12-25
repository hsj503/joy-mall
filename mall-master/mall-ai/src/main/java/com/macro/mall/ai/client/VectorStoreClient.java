package com.macro.mall.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.config.AiProperties;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 向量召回客户端：默认走 Dify 知识库检索 API（ES 7.17 无原生 knn）。
 *
 * <p>设计文档中的 search 返回 List&lt;HybridItem&gt;，HybridItem 属于 T03 领域模型；
 * T02 先返回内部轻量命中项 VectorHit，T03 再映射为 HybridItem。Milvus/Qdrant 外接
 * 仅预留getDataSources()说明，当前不引入 SDK、不做实现。</p>
 *
 * <p>mock-mode=true 返回一条 [MOCK] 命中，不发起真实 HTTP 请求。</p>
 */
@Component
public class VectorStoreClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(VectorStoreClient.class);

    private final WebClient webClient;
    private final AiProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public VectorStoreClient(@Qualifier("aiWebClient") WebClient webClient, AiProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    /**
     * 向量/知识库召回。
     *
     * @param query 查询文本
     * @param topN  返回条数上限
     * @return 命中列表；Provider 异常时返回空列表并记日志，由网关降级
     */
    public List<VectorHit> search(String query, int topN) {
        if (properties.getProvider().isMockMode()) {
            VectorHit hit = new VectorHit("[MOCK] sku", "[MOCK] vector hit", 0.8D);
            return Collections.singletonList(hit);
        }
        if (properties.getDify().getDatasetId() == null || properties.getDify().getDatasetId().isEmpty()) {
            LOGGER.warn("Dify datasetId 未配置，向量召回返回空结果");
            return Collections.emptyList();
        }
        Map<String, Object> body = new HashMap<>();
        body.put("dataset_id", properties.getDify().getDatasetId());
        body.put("query", query);
        body.put("top_k", topN);
        try {
            String response = webClient.post()
                    .uri(properties.getDify().getBaseUrl() + "/datasets/search")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getDify().getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofMillis(properties.getDify().getTimeoutMs()))
                    .block();
            return parseHits(response);
        } catch (Exception e) {
            LOGGER.warn("向量召回失败，返回空结果 apiPath=/datasets/search", e);
            return Collections.emptyList();
        }
    }

    private List<VectorHit> parseHits(String response) {
        if (response == null || response.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            JsonNode root = objectMapper.readTree(response);
            JsonNode dataNode = root.has("data") ? root.get("data") : root;
            if (dataNode == null || !dataNode.isArray()) {
                return Collections.emptyList();
            }
            List<VectorHit> hits = new ArrayList<>();
            for (JsonNode node : dataNode) {
                String id = node.path("id").asText(node.path("sku_id").asText(""));
                String text = node.path("text").asText(node.path("content").asText(""));
                double score = node.path("score").asDouble(0D);
                hits.add(new VectorHit(id, text, score));
            }
            return hits;
        } catch (Exception e) {
            LOGGER.warn("向量召回结果解析失败", e);
            return Collections.emptyList();
        }
    }

    /**
     * 预留：未来外接 Milvus/Qdrant 时在此返回可选数据源清单，T02 不实现。
     */
    public List<String> getDataSources() {
        return Collections.singletonList("dify-knowledge-base");
    }

    /** 向量召回命中项，T03 可映射为 HybridItem */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VectorHit {
        private String id;
        private String text;
        private Double score;
    }
}
