package com.macro.mall.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.enums.ProviderEnum;
import com.macro.mall.common.constant.AiErrorCode;
import com.macro.mall.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.reactive.MockClientHttpRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class ModelClientTest {
    private static final String BASE = "http://localhost:9000/custom/v1";
    private static final String KEY = "placeholder-for-tests";
    private static final String ANSWER = """
            {"choices":[{"finish_reason":"stop","message":{"content":"  推荐这款  ",
            "reasoning_content":"内部推理","refusal":null}}]}
            """;
    private final AiProperties properties = new AiProperties();
    private final AiProperties.Model model = properties.getModel();
    private MockClientHttpRequest request;
    private int attempts;

    @BeforeEach
    void configure() {
        properties.getProvider().setMockMode(false);
        model.setProvider(ProviderEnum.DEEPSEEK);
        model.setBaseUrl(BASE);
        model.setName("deepseek-flash");
        model.setMaxTokens(512);
        model.setApiKey(KEY);
    }

    @ParameterizedTest
    @EnumSource(value = ProviderEnum.class, names = {"DEEPSEEK", "OPENAI", "OPENAI_COMPATIBLE", "QWEN",
            "GEMINI", "GLM", "MOONSHOT", "DOUBAO", "SILICONFLOW"})
    void chatCompletionsUsesOnlyTheSelectedProvidersParameters(ProviderEnum provider) throws IOException {
        model.setProvider(provider);
        if (provider != ProviderEnum.DEEPSEEK) {
            model.setName("custom/model");
        }
        assertEquals("推荐这款", client(ANSWER).complete("导购", "推荐手机"));
        JsonNode body = requestBody("/chat/completions");
        assertEquals("Bearer " + KEY, request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        assertNull(request.getHeaders().getFirst("x-api-key"));
        assertEquals(2, body.path("messages").size());
        assertEquals("system", body.at("/messages/0/role").textValue());
        assertEquals("导购", body.at("/messages/0/content").textValue());
        assertEquals("user", body.at("/messages/1/role").textValue());
        assertEquals("推荐手机", body.at("/messages/1/content").textValue());
        boolean openAi = provider == ProviderEnum.OPENAI;
        assertEquals(512, body.path(openAi ? "max_completion_tokens" : "max_tokens").intValue());
        assertFalse(body.has(openAi ? "max_tokens" : "max_completion_tokens"));
        if (provider == ProviderEnum.DEEPSEEK) {
            assertEquals("disabled", body.at("/thinking/type").textValue());
        } else {
            assertFalse(body.has("thinking"));
        }
    }

    @Test
    void anthropicUsesNativeMessagesAndOnlyReturnsTextBlocks() throws IOException {
        model.setProvider(ProviderEnum.ANTHROPIC);
        model.setName("claude-test");
        String result = client("""
                {"stop_reason":"end_turn","content":[{"type":"thinking","thinking":"内部推理"},
                {"type":"text","text":"推荐"},{"type":"text","text":"手机"}]}
                """).complete("导购", "推荐手机");
        assertEquals("推荐手机", result);
        JsonNode body = requestBody("/messages");
        assertEquals(KEY, request.getHeaders().getFirst("x-api-key"));
        assertEquals("2023-06-01", request.getHeaders().getFirst("anthropic-version"));
        assertNull(request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        assertEquals("导购", body.path("system").textValue());
        assertEquals(1, body.path("messages").size());
        assertEquals("user", body.at("/messages/0/role").textValue());
        assertEquals("推荐手机", body.at("/messages/0/content").textValue());
        assertEquals(512, body.path("max_tokens").intValue());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"choices\":[{\"message\":{\"content\":\"回答\"}}]}",
            "{\"choices\":[{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"回答\"}]}}]}",
            "{\"choices\":[{\"finish_reason\":null,\"message\":{\"content\":\"回答\"}}]}"
    })
    void localCompatibleServerMayOmitKeyAndFinishReason(String response) {
        model.setProvider(ProviderEnum.OPENAI_COMPATIBLE);
        model.setApiKey("");
        assertEquals("回答", client(response).complete("导购", "问题"));
        assertNull(request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
    }

    @Test
    void missingVendorKeyFailsBeforeSending() {
        model.setApiKey("");
        ModelClient client = client(ANSWER);
        assertThrows(IllegalArgumentException.class, () -> client.complete("导购", "问题"));
        assertEquals(0, attempts);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "null", "invalid", "{\"choices\":[]}", ANSWER + "garbage",
            "{\"choices\":[{\"message\":{\"content\":null,\"reasoning_content\":\"私密\"}}]}",
            "{\"choices\":[{\"message\":{\"content\":\"   \"}}]}",
            "{\"choices\":[{\"message\":{\"content\":42}}]}",
            "{\"choices\":[{\"message\":{\"content\":\"Bearer " + KEY + "\"}}]}",
            "{\"choices\":[{\"message\":{\"content\":\"部分\",\"tool_calls\":[{}]}}]}",
            "{\"choices\":[{\"message\":{\"content\":\"正文\",\"refusal\":\"拒绝\"}}]}",
            "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"部分\"}}]}",
            "{\"choices\":[{\"finish_reason\":\"content_filter\",\"message\":{\"content\":\"部分\"}}]}",
            "{\"error\":\"私密\",\"choices\":[{\"message\":{\"content\":\"部分\"}}]}"
    })
    void malformedOrIncompleteResponseIsNeverShownAsAnAnswer(String response) {
        assertFailure(client(response), AiErrorCode.AI_SCHEMA_INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"max_tokens", "refusal", "tool_use", "pause_turn"})
    void anthropicDiscardsPartialText(String reason) {
        model.setProvider(ProviderEnum.ANTHROPIC);
        assertFailure(client("""
                {"stop_reason":"%s","content":[{"type":"text","text":"部分"}]}
                """.formatted(reason)), AiErrorCode.AI_SCHEMA_INVALID);
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"PARTIAL_CONTENT", "FOUND", "UNAUTHORIZED", "TOO_MANY_REQUESTS"})
    void httpFailureDoesNotExposeBodyOrRetry(HttpStatus status) {
        assertFailure(client(Mono.just(ClientResponse.create(status).body(ANSWER + KEY).build())),
                AiErrorCode.AI_PROVIDER_UNAVAILABLE);
    }

    @Test
    void transportErrorIsSanitized() {
        assertFailure(client(Mono.error(new IllegalStateException(KEY))), AiErrorCode.AI_PROVIDER_UNAVAILABLE);
    }

    @Test
    void stalledRequestHonorsGatewayTimeout() {
        properties.getTimeout().setGatewayMs(40);
        ModelClient client = client(Mono.never());
        assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> assertFailure(client, AiErrorCode.AI_PROVIDER_UNAVAILABLE));
    }

    private void assertFailure(ModelClient client, AiErrorCode code) {
        ApiException failure = assertThrows(ApiException.class, () -> client.complete("导购", "问题"));
        assertEquals(code, failure.getErrorCode());
        assertEquals(code.getMessage(), failure.getMessage());
        assertNull(failure.getCause());
        assertEquals(1, attempts);
    }

    private ModelClient client(String body) {
        return client(Mono.just(ClientResponse.create(HttpStatus.OK)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE).body(body).build()));
    }

    private ModelClient client(Mono<ClientResponse> response) {
        WebClient webClient = WebClient.builder().exchangeFunction(req -> Mono.defer(() -> {
            attempts++;
            request = new MockClientHttpRequest(req.method(), req.url());
            return req.writeTo(request, ExchangeStrategies.withDefaults()).then(response);
        })).build();
        return new ModelClient(webClient, properties);
    }

    private JsonNode requestBody(String path) throws IOException {
        assertEquals(1, attempts);
        assertEquals(HttpMethod.POST, request.getMethod());
        assertEquals(BASE + path, request.getURI().toString());
        assertEquals(MediaType.APPLICATION_JSON, request.getHeaders().getContentType());
        String json = request.getBodyAsString().block();
        assertNotNull(json);
        assertFalse(json.contains(KEY));
        JsonNode body = new ObjectMapper().readTree(json);
        assertEquals(model.getName(), body.path("model").textValue());
        assertFalse(body.path("stream").asBoolean(true));
        return body;
    }
}
