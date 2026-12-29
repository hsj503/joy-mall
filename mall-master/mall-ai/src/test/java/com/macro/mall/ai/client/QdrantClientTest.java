package com.macro.mall.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.config.AiProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.junit.jupiter.api.Assertions.*;

class QdrantClientTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String BASE = "/collections/joymall_products_bge_m3_v1";
    private static final String OWNER = "joymall/bge-m3/v1";

    private final Queue<Object> replies = new ConcurrentLinkedQueue<>();
    private final List<Request> calls = Collections.synchronizedList(new ArrayList<>());
    private final AiProperties properties = new AiProperties();
    private HttpServer server;
    private QdrantClient client;
    private VectorStoreClient recall;

    private record Request(String path, JsonNode body, String auth) {}

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(new Request(exchange.getRequestMethod() + " " + exchange.getRequestURI(),
                        JSON.readTree(exchange.getRequestBody()), exchange.getRequestHeaders().getFirst("Authorization")));
                Object next = replies.poll();
                if (next == null) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                byte[] data = JSON.writeValueAsBytes(next);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, data.length);
                exchange.getResponseBody().write(data);
            }
        });
        server.start();
        properties.getProvider().setMockMode(false);
        properties.getModel().setApiKey("test-only");
        properties.getVector().setEnabled(true);
        properties.getVector().setEmbeddingPort(server.getAddress().getPort());
        properties.getVector().setQdrantPort(server.getAddress().getPort());
        WebClient web = WebClient.create();
        client = new QdrantClient(web, properties);
        recall = new VectorStoreClient(web, properties, client);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void qdrant(Object result) {
        replies.add(Map.of("status", "ok", "result", result));
    }

    private static Map<String, Object> embedding(int index, int value) {
        return Map.of("index", index, "embedding", Collections.nCopies(1024, value));
    }

    @Test
    void realHttpCarriesNoModelKeyOrProductTextToQdrant() {
        replies.add(Map.of("model", "bge-m3", "data", List.of(embedding(0, 1))));
        qdrant(Map.of("points", List.of(Map.of("id", 37, "score", 0.8), Map.of("id", 37, "score", 0.7),
                Map.of("id", 7, "score", 0.01), Map.of("id", "sku-9", "score", 0.9))));
        List<VectorStoreClient.VectorHit> hits = recall.search("地铁通勤", 4);
        assertEquals(1, hits.size());
        assertEquals("37", hits.get(0).getId());
        assertEquals("", hits.get(0).getText());
        assertEquals("POST /v1/embeddings", calls.get(0).path());
        assertEquals("地铁通勤", calls.get(0).body().at("/input/0").textValue());
        Request search = calls.get(1);
        assertEquals("POST " + BASE + "/points/query", search.path());
        assertEquals(1024, search.body().path("query").size());
        assertEquals(OWNER, search.body().at("/filter/must/0/match/value").textValue());
        assertFalse(search.body().toString().contains("地铁通勤"));
        calls.forEach(call -> assertNull(call.auth()));
    }

    @Test
    void retainsCandidatesAboveThresholdUntilPublicationAndPriceChecks() {
        replies.add(Map.of("model", "bge-m3", "data", List.of(embedding(0, 1))));
        qdrant(Map.of("points", List.of(Map.of("id", 44, "score", 0.46), Map.of("id", 2, "score", 0.44))));
        assertEquals(List.of("44", "2"), recall.search("地铁通勤想安静听歌", 4).stream()
                .map(VectorStoreClient.VectorHit::getId).toList());
        replies.add(Map.of("model", "bge-m3", "data", List.of(embedding(0, 1))));
        qdrant(Map.of("points", List.of(Map.of("id", 2, "score", 0.58), Map.of("id", 1, "score", 0.57),
                Map.of("id", 13, "score", 0.43))));
        assertEquals(List.of("2", "1", "13"), recall.search("定位行李", 3).stream()
                .map(VectorStoreClient.VectorHit::getId).toList());
    }

    @Test
    void disabledAndMockModesIssueNoRequests() {
        properties.getVector().setEnabled(false);
        assertTrue(recall.search("手机", 3).isEmpty());
        properties.getVector().setEnabled(true);
        properties.getProvider().setMockMode(true);
        assertFalse(client.enabled());
        assertTrue(recall.search("手机", 3).get(0).getText().startsWith("[MOCK]"));
        assertTrue(calls.isEmpty());
    }

    @Test
    void invalidEmbeddingAndHttpFailureDegradeWithoutMakingUpCandidates() {
        for (Object row : List.of(embedding(0, 0), embedding(1, 1), Map.of("index", 0, "embedding", List.of(1)))) {
            replies.add(Map.of("model", "bge-m3", "data", List.of(row)));
            assertTrue(recall.search("手机", 3).isEmpty());
        }
        assertTrue(recall.search("手机", 3).isEmpty()); // 本机服务 503
        assertEquals(4, calls.size());
        assertTrue(calls.stream().allMatch(c -> c.path().equals("POST /v1/embeddings")));
        replies.add(Map.of("model", "bge-m3", "data", List.of(embedding(0, 1))));
        assertTrue(recall.search("手机", 3).isEmpty()); // Qdrant 503
        assertEquals(6, calls.size());
    }

    @Test
    void createsOnlyDedicatedCollectionAndRejectsForeignMetadata() {
        Map<String, Object> vectors = Map.of("vectors", Map.of("size", 1024, "distance", "Cosine"));
        qdrant(Map.of("exists", false));
        qdrant(true);
        qdrant(Map.of("config", Map.of("params", vectors, "metadata", Map.of("owner", OWNER))));
        client.ensureCollection();
        assertEquals("PUT " + BASE, calls.get(1).path());
        assertEquals(OWNER, calls.get(1).body().at("/metadata/owner").textValue());
        qdrant(Map.of("exists", true));
        qdrant(Map.of("config", Map.of("params", vectors)));
        assertThrows(IllegalStateException.class, client::ensureCollection);
        assertEquals(5, calls.size());
        assertEquals(1, calls.stream().filter(c -> c.path().startsWith("PUT")).count());
    }

    @Test
    void scrollAndWritesAreScopedAndUseReturnedEmbeddingIndices() throws Exception {
        qdrant(Map.of("points", List.of(Map.of("id", 2, "payload", Map.of("owner", OWNER, "hash", "old"))),
                "next_page_offset", 3));
        qdrant(JSON.readTree("""
                {"points": [], "next_page_offset": null}
                """));
        assertEquals(Map.of(2L, "old"), client.fingerprints());
        assertEquals(3, calls.get(1).body().path("offset").intValue());

        replies.add(Map.of("model", "bge-m3", "data", List.of(embedding(1, 4), embedding(0, 3))));
        qdrant(Map.of("status", "completed"));
        Map<Long, String> texts = new LinkedHashMap<>();
        texts.put(10L, "平板");
        texts.put(20L, "手表");
        client.upsert(texts, Map.of(10L, "a", 20L, "b"));
        Request put = calls.get(3);
        assertEquals("PUT " + BASE + "/points?wait=true", put.path());
        assertEquals(10, put.body().at("/points/0/id").intValue());
        assertEquals(3, put.body().at("/points/0/vector/0").intValue());
        assertEquals("b", put.body().at("/points/1/payload/hash").textValue());
        assertFalse(put.body().toString().contains("平板"));
        qdrant(Map.of("status", "completed"));
        client.delete(List.of(2L));
        Request delete = calls.get(4);
        assertEquals("POST " + BASE + "/points/delete?wait=true", delete.path());
        assertEquals(OWNER, delete.body().at("/filter/must/0/must/0/match/value").textValue());
        assertEquals(2, delete.body().at("/filter/must/1/has_id/0").intValue());
    }
}
