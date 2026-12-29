package com.macro.mall.ai.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.client.DifyClient;
import com.macro.mall.ai.client.FastGPTClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.config.WebClientConfig;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiCopyRequest;
import com.macro.mall.ai.domain.RecallItem;
import com.macro.mall.ai.enums.ProviderEnum;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import com.macro.mall.ai.service.AiCallLogService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 使用真实 HTTP 编解码和本机回环服务，验证网关与模型协议，不使用任何在线账号。 */
class ModelProtocolIntegrationTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @ParameterizedTest
    @EnumSource(value = ProviderEnum.class, names = {"DEEPSEEK", "ANTHROPIC", "OPENAI_COMPATIBLE"})
    void chatAndCopyUseActualHttpProtocol(ProviderEnum provider) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        boolean anthropic = provider == ProviderEnum.ANTHROPIC;
        List<JsonNode> requests = Collections.synchronizedList(new ArrayList<>());
        server.createContext(anthropic ? "/v1/messages" : "/v1/chat/completions", exchange -> {
            try (exchange) {
                String credential = exchange.getRequestHeaders().getFirst(anthropic ? "x-api-key" : "Authorization");
                if (!"POST".equals(exchange.getRequestMethod())
                        || !(anthropic ? "test-only" : "Bearer test-only").equals(credential)) {
                    exchange.sendResponseHeaders(401, -1);
                    return;
                }
                requests.add(JSON.readTree(exchange.getRequestBody()));
                String response = anthropic
                        ? "{\"stop_reason\":\"end_turn\",\"content\":[{\"type\":\"text\",\"text\":\"测试输出\"}]}"
                        : "\n\n{\"choices\":[{\"message\":{\"content\":\"测试输出\"},\"finish_reason\":\"stop\"}]}";
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            AiProperties properties = new AiProperties();
            properties.getProvider().setMockMode(false);
            properties.getModel().setProvider(provider);
            properties.getModel().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/");
            properties.getModel().setApiKey("test-only");
            if (provider != ProviderEnum.DEEPSEEK) properties.getModel().setName("test-model");
            ProductLookupMapper products = mock(ProductLookupMapper.class);
            when(products.findForCopy(37L)).thenReturn(RecallItem.builder().name("甲手机").subTitle("浅粉色").build());
            AiGateway gateway = new AiGateway(mock(DifyClient.class), mock(FastGPTClient.class),
                    mock(VectorStoreClient.class), mock(AiCallLogService.class), properties,
                    new WebClientConfig().modelClient(properties), products);
            AiChatRequest chat = new AiChatRequest();
            chat.setQuestion("推荐手机");
            chat.setCatalogContext("{\"items\":[{\"name\":\"甲手机\"}]}");
            assertEquals("测试输出", gateway.chat(chat).getAnswer());
            AiCopyRequest copy = new AiCopyRequest();
            copy.setSkuId(37L);
            copy.setType("subtitle");
            assertEquals("测试输出", gateway.generateCopy(copy).getText());
            assertEquals(2, requests.size());
            String path = anthropic ? "/messages/0/content" : "/messages/1/content";
            assertTrue(requests.get(0).at(path).asText().contains("推荐手机"));
            assertTrue(requests.get(1).at(path).asText().contains("浅粉色"));
            assertTrue(requests.stream().noneMatch(body -> body.toString().contains("test-only")));
            if (provider == ProviderEnum.DEEPSEEK) {
                assertEquals("deepseek-flash", requests.get(0).path("model").asText());
                assertEquals("disabled", requests.get(0).at("/thinking/type").asText());
            }
        } finally {
            server.stop(0);
        }
    }
}
