package com.macro.mall.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.macro.mall.ai.client.VectorStoreClient.VectorHit;
import com.macro.mall.ai.config.AiProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 本机 BGE-M3 + Qdrant。各语料使用独立集合，仅保存 ID、向量、归属和内容摘要。 */
@Component
public class QdrantClient {
    enum Corpus {
        PRODUCT("", "joymall/bge-m3/v1"),
        HELP("_help_v1", "joymall/help/bge-m3/v1");

        private final String suffix;
        private final String owner;

        Corpus(String suffix, String owner) {
            this.suffix = suffix;
            this.owner = owner;
        }
    }

    static final int UPSERT_BATCH = 8;
    static final int DELETE_BATCH = 100;
    private static final int DIMENSIONS = 1024;
    private static final String MODEL = "bge-m3";
    private static final Duration SYNC_TIMEOUT = Duration.ofSeconds(8);

    private final WebClient web;
    private final AiProperties properties;
    private final AiProperties.Vector config;
    private final Corpus corpus;
    private final Map<String, Object> ownerFilter;
    private final String collection;
    private final String encoder;

    @Autowired
    public QdrantClient(@Qualifier("aiWebClient") WebClient web, AiProperties properties) {
        this(web, properties, Corpus.PRODUCT);
    }

    QdrantClient(WebClient web, AiProperties properties, Corpus corpus) {
        this.web = web;
        this.properties = properties;
        this.config = properties.getVector();
        this.corpus = corpus;
        this.ownerFilter = Map.of("must", List.of(Map.of("key", "owner", "match", Map.of("value", corpus.owner))));
        this.collection = "http://127.0.0.1:" + config.getQdrantPort() + "/collections/"
                + config.getCollection() + corpus.suffix;
        this.encoder = "http://127.0.0.1:" + config.getEmbeddingPort() + "/v1/embeddings";
    }

    public boolean enabled() {
        return !properties.getProvider().isMockMode() && config.isEnabled();
    }

    /** 两次 HTTP 共享一个检索时限。空结果和异常由上层按关键词单路处理。 */
    public List<VectorHit> search(String query, int topN) {
        if (!enabled() || query == null || query.isBlank() || query.length() > 2048 || topN <= 0) {
            return List.of();
        }
        int limit = Math.min(topN, 50);
        JsonNode result = embed(List.of(query))
                .flatMap(vectors -> post("/points/query", Map.of(
                        "query", vectors.get(0), "filter", ownerFilter, "limit", limit,
                        "score_threshold", config.getMinScore(), "with_payload", false, "with_vector", false)))
                .block(Duration.ofMillis(config.getTimeoutMs()));
        JsonNode points = result.path("points");
        require(points.isArray());
        Map<Long, VectorHit> hits = new LinkedHashMap<>();
        for (JsonNode point : points) {
            JsonNode id = point.path("id");
            JsonNode score = point.path("score");
            if (!positiveId(id) || !score.isNumber()) continue;
            double value = score.asDouble();
            if (!Double.isFinite(value) || value < config.getMinScore() || (corpus == Corpus.HELP && value <= 0)) {
                continue;
            }
            hits.putIfAbsent(id.longValue(), new VectorHit(id.asText(), "", value));
            if (hits.size() >= limit) break;
        }
        return List.copyOf(hits.values());
    }

    /** 只创建不存在的集合。名称冲突或向量空间不匹配时停止写入，绝不重建覆盖。 */
    public void ensureCollection() {
        JsonNode exists = get("/exists").path("exists");
        require(exists.isBoolean());
        if (!exists.asBoolean()) {
            JsonNode created = put("", Map.of("vectors", Map.of("size", DIMENSIONS, "distance", "Cosine"),
                    "metadata", Map.of("owner", corpus.owner)));
            require(created.isBoolean() && created.asBoolean());
        }
        JsonNode actual = get("").path("config");
        JsonNode vectors = actual.path("params").path("vectors");
        require(corpus.owner.equals(actual.path("metadata").path("owner").asText())
                && vectors.path("size").asInt() == DIMENSIONS && "Cosine".equals(vectors.path("distance").asText()));
    }

    /** 滚动读取归本服务管理的摘要。任一页不完整时终止本轮同步，避免误清理。 */
    public Map<Long, String> fingerprints() {
        Map<Long, String> hashes = new HashMap<>();
        Map<String, Object> body = new HashMap<>(Map.of("limit", 128,
                "with_vector", false, "with_payload", List.of("owner", "hash")));
        // FAQ 专属集合须逐点核验归属。预先过滤会漏掉同 ID 的外来点，导致 upsert 覆盖它。
        if (corpus == Corpus.PRODUCT) body.put("filter", ownerFilter);
        long offset = 0;
        while (true) {
            JsonNode page = post("/points/scroll", body).block(SYNC_TIMEOUT);
            require(page.path("points").isArray() && page.has("next_page_offset"));
            for (JsonNode point : page.path("points")) {
                JsonNode id = point.path("id");
                JsonNode payload = point.path("payload");
                require(positiveId(id) && corpus.owner.equals(payload.path("owner").asText()));
                require(hashes.put(id.longValue(), payload.path("hash").asText("")) == null);
            }
            JsonNode next = page.path("next_page_offset");
            if (next.isNull()) return hashes;
            require(positiveId(next) && next.longValue() > offset);
            offset = next.longValue();
            body.put("offset", offset);
        }
    }

    public void upsert(Map<Long, String> texts, Map<Long, String> hashes) {
        require(!texts.isEmpty() && texts.size() <= UPSERT_BATCH && texts.keySet().equals(hashes.keySet()));
        List<Long> ids = List.copyOf(texts.keySet());
        List<JsonNode> vectors = embed(ids.stream().map(texts::get).toList()).block(SYNC_TIMEOUT);
        List<Map<String, Object>> points = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            Long id = ids.get(i);
            require(id > 0);
            points.add(Map.of("id", id, "vector", vectors.get(i),
                    "payload", Map.of("owner", corpus.owner, "hash", hashes.get(id))));
        }
        completed(put("/points?wait=true", Map.of("points", points)));
    }

    public void delete(List<Long> ids) {
        require(!ids.isEmpty() && ids.size() <= DELETE_BATCH && ids.stream().allMatch(id -> id > 0));
        // 同时检查归属与 ID，防止滚动读取后误删其他来源的点。
        Map<String, Object> filter = Map.of("must", List.of(ownerFilter, Map.of("has_id", ids)));
        completed(post("/points/delete?wait=true", Map.of("filter", filter)).block(SYNC_TIMEOUT));
    }

    private Mono<List<JsonNode>> embed(List<String> texts) {
        require(enabled());
        return web.post().uri(encoder).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("input", texts, "model", MODEL))
                .retrieve().bodyToMono(JsonNode.class)
                .switchIfEmpty(Mono.error(new IllegalStateException("嵌入服务未返回结果")))
                .map(response -> {
                    JsonNode rows = response.path("data");
                    require(MODEL.equals(response.path("model").asText()) && rows.isArray() && rows.size() == texts.size());
                    JsonNode[] ordered = new JsonNode[texts.size()];
                    for (JsonNode row : rows) {
                        JsonNode index = row.path("index");
                        int i = index.asInt(-1);
                        require(index.isIntegralNumber() && index.canConvertToInt()
                                && i >= 0 && i < ordered.length && ordered[i] == null);
                        JsonNode vector = row.path("embedding");
                        require(vector.isArray() && vector.size() == DIMENSIONS);
                        double norm = 0;
                        for (JsonNode value : vector) {
                            require(value.isNumber());
                            norm += value.asDouble() * value.asDouble();
                        }
                        require(Double.isFinite(norm) && norm > 0);
                        ordered[i] = vector;
                    }
                    return List.of(ordered);
                });
    }

    private JsonNode get(String path) {
        return response(web.get().uri(collection + path)).block(SYNC_TIMEOUT);
    }

    private JsonNode put(String path, Object body) {
        return response(web.put().uri(collection + path).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)).block(SYNC_TIMEOUT);
    }

    private Mono<JsonNode> post(String path, Object body) {
        return response(web.post().uri(collection + path).contentType(MediaType.APPLICATION_JSON).bodyValue(body));
    }

    private Mono<JsonNode> response(WebClient.RequestHeadersSpec<?> request) {
        require(enabled());
        return request.retrieve().bodyToMono(JsonNode.class)
                .switchIfEmpty(Mono.error(new IllegalStateException("Qdrant 未返回结果")))
                .map(body -> {
                    require("ok".equals(body.path("status").asText()) && body.hasNonNull("result"));
                    return body.path("result");
                });
    }

    private static boolean positiveId(JsonNode id) {
        return id.isIntegralNumber() && id.canConvertToLong() && id.longValue() > 0;
    }

    private void completed(JsonNode result) {
        require("completed".equals(result.path("status").asText()));
    }

    private void require(boolean valid) {
        if (!valid) {
            String source = corpus == Corpus.PRODUCT ? "商品" : "FAQ";
            throw new IllegalStateException(source + "向量数据或集合配置不符合预期");
        }
    }
}
