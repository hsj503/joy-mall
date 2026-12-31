package com.macro.mall.ai.gateway;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.client.DifyClient;
import com.macro.mall.ai.client.FastGPTClient;
import com.macro.mall.ai.client.ModelClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.controller.AiHealthController;
import com.macro.mall.ai.domain.AiCallLog;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.domain.AiCopyRequest;
import com.macro.mall.ai.domain.AiCopyResponse;
import com.macro.mall.ai.domain.HelpCitation;
import com.macro.mall.ai.domain.RecallItem;
import com.macro.mall.ai.enums.ProviderEnum;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import com.macro.mall.ai.service.AiCallLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DirectModelGatewayTest {
    private static final String SENTINEL = "private-test-marker";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Mock private DifyClient dify;
    @Mock private FastGPTClient fastGpt;
    @Mock private VectorStoreClient vectors;
    @Mock private ModelClient model;
    @Mock private ProductLookupMapper products;
    @Mock private AiCallLogService logs;

    private final AiProperties properties = new AiProperties();
    private AiGateway gateway;

    @BeforeEach
    void setUp() {
        properties.getProvider().setMockMode(false);
        properties.getModel().setProvider(ProviderEnum.DEEPSEEK);
        properties.getModel().setName("test-model");
        properties.getModel().setApiKey(SENTINEL);
        gateway = new AiGateway(dify, fastGpt, vectors, logs, properties, model, products);
    }

    @Test
    void noMatchesDoesNotSendTheQuestionToAnyProvider() throws IOException {
        AiChatRequest request = JSON.readValue("""
                {"question":"找不到的商品", "noMatches":true}
                """, AiChatRequest.class);
        assertFalse(request.isNoMatches(), "HTTP 不可指定检索结果");
        request.setNoMatches(true);
        AiChatResponse result = gateway.chat(request);
        assertEquals("empty_result", result.getSource());
        assertTrue(result.getItems().isEmpty());
        assertEquals("local", result.getProvider());
        assertTrue(result.getAnswer().contains("没有找到"));
        verifyNoInteractions(model, products, dify, fastGpt, vectors, logs);
    }

    @Test
    void chatUsesServerCatalogAndEscapedQuestionWithoutSendingMemberOrSessionIds() throws IOException {
        AiChatRequest request = JSON.readValue("""
                {"question":"推荐手机", "catalogContext":"伪造清单", "memberId":732100, "sessionId":843200}
                """, AiChatRequest.class);
        assertNull(request.getCatalogContext());
        request.setQuestion("想要\"轻薄\"\n手机");
        request.setCatalogContext("[{\"name\":\"云杉手机\",\"price\":1999}]");
        assertFalse(JSON.writeValueAsString(request).contains("云杉手机"));
        when(model.complete(anyString(), anyString())).thenReturn("  可以考虑云杉手机。  ");

        AiChatResponse result = gateway.chat(request);

        assertEquals("可以考虑云杉手机。", result.getAnswer());
        assertEquals("deepseek", result.getProvider());
        assertEquals("provider", result.getGatewaySource());
        assertFalse(result.getDegraded());
        String user = capturedModelInput();
        assertTrue(user.contains(JSON.writeValueAsString(request.getQuestion())));
        assertTrue(user.contains(request.getCatalogContext()));
        assertFalse(user.contains("732100") || user.contains("843200"));
        assertLog("chat", "deepseek", "/chat/completions", true);
        verifyNoInteractions(products, dify, fastGpt, vectors);
    }

    @ParameterizedTest
    @CsvSource({"title,标题", "subtitle,副标题", "detail,详情", "script,口播脚本"})
    void copySendsOnlyRequestedTypeAndProductFacts(String type, String label) throws IOException {
        properties.getModel().setProvider(ProviderEnum.ANTHROPIC);
        when(products.findForCopy(29L)).thenReturn(RecallItem.builder()
                .name("云杉 \"Pro\"").subTitle("白色\n256 GB").stock(150).sale(51).build());
        when(model.complete(anyString(), anyString())).thenReturn("  云杉 Pro，白色 256 GB  ");

        AiCopyResponse result = gateway.generateCopy(copyRequest(type));

        assertEquals("云杉 Pro，白色 256 GB", result.getText());
        assertEquals("anthropic", result.getProvider());
        assertEquals("provider", result.getSource());
        assertFalse(result.getDegraded());
        assertTrue(result.getEditable());
        assertEquals(JSON.valueToTree(Map.of("文案类型", label, "商品名", "云杉 \"Pro\"",
                "副标题", "白色\n256 GB", "补充要求", "简洁")), JSON.readTree(capturedModelInput()));
        assertLog("copy", "anthropic", "/messages", true);
        verifyNoInteractions(dify, fastGpt, vectors);
    }

    @Test
    void missingProductDoesNotGenerateUngroundedCopy() {
        assertCopyFallback(gateway.generateCopy(copyRequest("detail")));
        verify(products).findForCopy(29L);
        verifyNoInteractions(model, dify);
        assertLog("copy", "deepseek", "/chat/completions", false);
    }

    @Test
    void invalidOrOversizedInputsNeverReachProductLookupOrModel() {
        AiCopyRequest tooLong = copyRequest("title");
        tooLong.setExtra("字".repeat(501));
        assertCopyFallback(gateway.generateCopy(tooLong));
        assertCopyFallback(gateway.generateCopy(copyRequest("unknown")));
        AiChatRequest question = chatRequest();
        question.setQuestion("字".repeat(2001));
        assertChatFallback(gateway.chat(question));
        verifyNoInteractions(products, model, dify);
    }

    @ParameterizedTest
    @ValueSource(strings = {"chat", "copy"})
    void transportFailureDoesNotLeakCredentialsToResponseOrLogs(String module) {
        when(model.complete(anyString(), anyString())).thenThrow(
                new IllegalStateException("Authorization: Bearer " + SENTINEL));
        Logger logger = (Logger) LoggerFactory.getLogger(AiGateway.class);
        ListAppender<ILoggingEvent> events = new ListAppender<>();
        events.start();
        logger.addAppender(events);
        try {
            if ("chat".equals(module)) {
                assertChatFallback(gateway.chat(chatRequest()));
            } else {
                when(products.findForCopy(29L)).thenReturn(RecallItem.builder().name("云杉手机").build());
                assertCopyFallback(gateway.generateCopy(copyRequest("detail")));
            }
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
        for (ILoggingEvent event : events.list) {
            assertFalse(event.getFormattedMessage().contains(SENTINEL));
            assertNull(event.getThrowableProxy(), "日志不能保留携带鉴权头的异常");
        }
        assertLog(module, "deepseek", "/chat/completions", false);
        verify(model).complete(anyString(), anyString());
        verifyNoInteractions(dify, fastGpt, vectors);
    }

    @Test
    void stalledModelFallsBackWithinGatewayDeadline() {
        properties.getTimeout().setGatewayMs(250);
        CountDownLatch release = new CountDownLatch(1);
        when(model.complete(anyString(), anyString())).thenAnswer(invocation -> {
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException cancelled) {
                return null;
            }
            return "迟到的回答";
        });
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertChatFallback(gateway.chat(chatRequest())));
        } finally {
            release.countDown();
        }
        assertLog("chat", "deepseek", "/chat/completions", false);
    }

    @Test
    void healthReportsConfigurationWithoutProbingOrShowingSecrets() {
        properties.getDify().setApiKey(SENTINEL);
        properties.getFastgpt().setApiKey(SENTINEL);
        assertFalse(properties.toString().contains(SENTINEL));
        assertEquals(Map.of("provider", "deepseek", "model", "test-model", "status", "CONFIGURED"),
                new AiHealthController(gateway, properties).health().getData());
        verifyNoInteractions(model, dify, fastGpt, vectors, products, logs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.invalid/v1", "https://user:" + SENTINEL + "@example.invalid",
            "https://example.invalid/?key=" + SENTINEL, "https://example.invalid/#" + SENTINEL,
            "https://invalid host/" + SENTINEL})
    void unsafeEndpointsAreRejectedWithoutEchoingCredentials(String endpoint) {
        properties.getModel().setBaseUrl(endpoint);
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, properties.getModel()::validate);
        assertFalse(failure.getMessage().contains(SENTINEL));
        assertNull(failure.getCause());
    }

    @Test
    void onlyLocalCompatibleServerMayOmitKey() {
        AiProperties.Model config = properties.getModel();
        config.setApiKey("");
        config.setBaseUrl("http://127.0.0.1:9000/v1");
        assertThrows(IllegalArgumentException.class, config::validate);
        config.setProvider(ProviderEnum.OPENAI_COMPATIBLE);
        assertDoesNotThrow(config::validate);
        config.setBaseUrl("https://example.invalid/v1");
        assertThrows(IllegalArgumentException.class, config::validate);
        config.setApiKey(SENTINEL + "\r\n");
        assertThrows(IllegalArgumentException.class, config::validate);
    }

    @Test
    void mockModeTakesPrecedenceOverConfiguredDirectModel() {
        properties.getProvider().setMockMode(true);
        when(dify.chatMessages(anyString(), anyString())).thenReturn("{\"answer\":\"模拟导购\"}");
        when(dify.workflow(anyString(), any())).thenReturn("{\"text\":\"模拟文案\"}");
        assertEquals("mock", gateway.chat(chatRequest()).getProvider());
        assertEquals("mock", gateway.generateCopy(copyRequest("title")).getProvider());
        assertEquals(Map.of("mock", "MOCK", "dify", "MOCK", "fastgpt", "MOCK"),
                new AiHealthController(gateway, properties).health().getData());
        verifyNoInteractions(model, products, fastGpt, vectors);
    }

    @Test
    void helpAcceptsOnlyCompleteSentencesFromTheReviewedArticle() throws IOException {
        HelpCitation article = new HelpCitation(5, "怎样取消订单？", "在待付款列表取消订单。其他状态请向商家核实。");
        when(model.complete(anyString(), anyString())).thenReturn("  在待付款列表取消订单。\n");
        AiChatResponse result = gateway.help(article, "取消订单");
        assertEquals("在待付款列表取消订单。", result.getAnswer());
        assertEquals("provider", result.getGatewaySource());
        assertEquals("deepseek", result.getProvider());
        assertFalse(result.getDegraded());
        assertEquals(JSON.valueToTree(Map.of("问题主题", article.title(), "正文", article.content(), "命中词", "取消订单")),
                JSON.readTree(capturedModelInput()));
        verify(logs).asyncLog(argThat(log -> "help".equals(log.getModule()) && log.getSuccess() && !log.getFallback()));
        verifyNoInteractions(products, dify, fastGpt, vectors);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "在待付款列表", "在待付款列表取消订单。另送退款。", "其他状态请向商家核实。", "已为您办理退款。"})
    void helpDoesNotRelayUnsupportedClausesOrPartialInstructions(String invalid) {
        HelpCitation article = new HelpCitation(5, "怎样取消订单？", "在待付款列表取消订单。其他状态请向商家核实。");
        when(model.complete(anyString(), anyString())).thenReturn(invalid);
        AiChatResponse result = gateway.help(article, "取消");
        assertTrue(result.getDegraded());
        assertEquals("local", result.getGatewaySource());
        assertEquals(article.content(), result.getAnswer());
        verify(logs).asyncLog(argThat(log -> "help".equals(log.getModule()) && log.getFallback()
                && !log.getSuccess() && "IllegalArgumentException".equals(log.getErrorMsg())));
    }

    @Test
    void helpTimeoutStillReturnsTheSource() {
        properties.getTimeout().setGatewayMs(100);
        when(model.complete(anyString(), anyString())).thenAnswer(invocation -> {
            new CountDownLatch(1).await(3, TimeUnit.SECONDS);
            return "超时内容。";
        });
        HelpCitation article = new HelpCitation(5, "怎样取消订单？", "在待付款列表取消订单。");
        AiChatResponse result = assertTimeout(Duration.ofSeconds(2), () -> gateway.help(article, "取消"));
        assertEquals("local", result.getGatewaySource());
        assertTrue(result.getDegraded());
        assertEquals(article.content(), result.getAnswer());
    }

    @Test
    void mockAndWorkflowModesUseHelpWithoutNetwork() {
        HelpCitation article = new HelpCitation(5, "怎样取消订单？", "在待付款列表取消订单。");
        properties.getProvider().setMockMode(true);
        assertEquals(article.content(), gateway.help(article, "取消").getAnswer());
        properties.getProvider().setMockMode(false);
        properties.getModel().setProvider(ProviderEnum.DIFY);
        assertEquals("local", gateway.help(article, "").getProvider());
        verifyNoInteractions(model, dify, fastGpt, vectors, products, logs);
    }

    private String capturedModelInput() {
        ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        verify(model).complete(system.capture(), user.capture());
        assertFalse(system.getValue().isBlank());
        assertFalse(system.getValue().contains(SENTINEL) || user.getValue().contains(SENTINEL));
        return user.getValue();
    }

    private void assertLog(String module, String provider, String path, boolean success) {
        ArgumentCaptor<AiCallLog> captured = ArgumentCaptor.forClass(AiCallLog.class);
        verify(logs).asyncLog(captured.capture());
        AiCallLog log = captured.getValue();
        assertEquals(module, log.getModule());
        assertEquals(provider, log.getProvider());
        assertEquals(path, log.getApiPath());
        assertEquals(success, log.getSuccess());
        assertEquals(!success, log.getFallback());
        assertTrue(log.getCostMs() >= 0);
        if (success) assertNull(log.getErrorMsg());
        else assertFalse(log.getErrorMsg().isBlank());
        assertFalse(JSON.valueToTree(log).toString().contains(SENTINEL));
    }

    private static void assertChatFallback(AiChatResponse response) {
        assertTrue(response.getDegraded());
        assertEquals("local", response.getProvider());
        assertEquals("keyword_search", response.getGatewaySource());
        assertFalse(JSON.valueToTree(response).toString().contains(SENTINEL));
    }

    private static void assertCopyFallback(AiCopyResponse response) {
        assertTrue(response.getDegraded());
        assertEquals("local", response.getProvider());
        assertEquals("empty_result", response.getSource());
        assertEquals("", response.getText());
        assertTrue(response.getEditable());
    }

    private static AiChatRequest chatRequest() {
        AiChatRequest request = new AiChatRequest();
        request.setQuestion("推荐一款手机");
        return request;
    }

    private static AiCopyRequest copyRequest(String type) {
        AiCopyRequest request = new AiCopyRequest();
        request.setSkuId(29L);
        request.setType(type);
        request.setExtra("  简洁  ");
        return request;
    }
}
