package com.macro.mall.ai.gateway;

import com.macro.mall.ai.client.DifyClient;
import com.macro.mall.ai.client.ModelClient;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import com.macro.mall.ai.client.FastGPTClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.client.QdrantClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.AiCopyRequest;
import com.macro.mall.ai.domain.AiCopyResponse;
import com.macro.mall.ai.service.AiCallLogService;
import com.macro.mall.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.web.reactive.function.client.WebClient;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * T02 QA 独立边界验证：补充工程师未覆盖的错误路径——
 * null 请求、空/空白响应、日志投递失败隔离、mock-mode 不发真实 HTTP、
 * 非 mock + 空 Key 的失败降级（不崩溃、不假成功）、降级响应字段完整性。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiQaBoundaryTest {

    @Mock
    private DifyClient difyClient;
    @Mock
    private FastGPTClient fastGPTClient;
    @Mock
    private VectorStoreClient vectorStoreClient;
    @Mock
    private AiCallLogService aiCallLogService;

    private AiProperties properties;
    private AiGateway gateway;

    @BeforeEach
    void setUp() {
        properties = new AiProperties();
        properties.getProvider().setMockMode(true);
        properties.getTimeout().setGatewayMs(2000);
        gateway = new AiGateway(difyClient, fastGPTClient, vectorStoreClient, aiCallLogService, properties,
                org.mockito.Mockito.mock(ModelClient.class), org.mockito.Mockito.mock(ProductLookupMapper.class));
    }

    @Test
    void nullRequestShouldFallbackWithoutThrowing() {
        AiCopyResponse response = assertDoesNotThrow(() -> gateway.generateCopy(null));
        assertTrue(response.getDegraded());
        assertEquals("", response.getText());
        verify(aiCallLogService).asyncLog(argThat(log -> !log.getSuccess() && log.getFallback()));
    }

    @Test
    void emptyProviderTextShouldFallback() {
        when(difyClient.workflow(anyString(), any())).thenReturn("{\"answer\":\"\"}");
        AiCopyResponse response = gateway.generateCopy(request());
        assertTrue(response.getDegraded());
        assertEquals("", response.getText());
    }

    @Test
    void blankProviderTextShouldFallback() {
        when(difyClient.workflow(anyString(), any())).thenReturn("{\"answer\":\"   \"}");
        AiCopyResponse response = gateway.generateCopy(request());
        assertTrue(response.getDegraded());
    }

    @Test
    void errorJsonShouldFallbackNotBeUsedAsCopy() {
        when(difyClient.workflow(anyString(), any())).thenReturn("{\"error\":\"rate limited\"}");
        AiCopyResponse response = gateway.generateCopy(request());
        assertTrue(response.getDegraded(), "错误响应 JSON 必须降级");
        assertEquals("", response.getText(), "不得把错误 JSON 原文当文案");
        verify(aiCallLogService).asyncLog(argThat(log -> !log.getSuccess() && log.getFallback()));
    }

    @Test
    void nestedEmptyAnswerShouldFallback() {
        when(difyClient.workflow(anyString(), any()))
                .thenReturn("{\"data\":{\"outputs\":{\"answer\":\"\"}}}");
        AiCopyResponse response = gateway.generateCopy(request());
        assertTrue(response.getDegraded());
        assertEquals("", response.getText());
    }

    @Test
    void jsonStringLiteralShouldBeUsedAsText() {
        when(difyClient.workflow(anyString(), any())).thenReturn("\"这是一段有效文案\"");
        AiCopyResponse response = gateway.generateCopy(request());
        assertFalse(response.getDegraded(), "JSON 字符串字面量非空时应作为正文");
        assertEquals("这是一段有效文案", response.getText());
    }

    @Test
    void plainTextResponseShouldBeUsedAsText() {
        when(difyClient.workflow(anyString(), any())).thenReturn("纯文本正文文案");
        AiCopyResponse response = gateway.generateCopy(request());
        assertFalse(response.getDegraded(), "非 JSON 纯文本应作为正文");
        assertEquals("纯文本正文文案", response.getText());
    }

    @Test
    void jsonNullShouldFallback() {
        when(difyClient.workflow(anyString(), any())).thenReturn("null");
        AiCopyResponse response = gateway.generateCopy(request());
        assertTrue(response.getDegraded(), "JSON null 应按无内容降级");
    }

    @Test
    void fallbackResponseMustCarryRequiredFields() {
        when(difyClient.workflow(anyString(), any())).thenThrow(new RuntimeException("boom"));
        AiCopyResponse response = gateway.generateCopy(request());
        assertTrue(response.getDegraded());
        assertNotNull(response.getSource());
        assertEquals("empty_result", response.getSource());
        assertEquals("local", response.getProvider());
        assertNotNull(response.getEditable());
    }

    @Test
    void logFailureShouldNotAffectBusinessResponse() {
        when(difyClient.workflow(anyString(), any()))
                .thenReturn("{\"answer\":\"ok\"}");
        doThrow(new RuntimeException("mq down")).when(aiCallLogService).asyncLog(any());
        AiCopyResponse response = assertDoesNotThrow(() -> gateway.generateCopy(request()));
        assertFalse(response.getDegraded());
        assertEquals("ok", response.getText());
    }

    @Test
    void fallbackPathLogFailureShouldNotRethrow() {
        when(difyClient.workflow(anyString(), any())).thenThrow(new RuntimeException("boom"));
        doThrow(new RuntimeException("mq down")).when(aiCallLogService).asyncLog(any());
        AiCopyResponse response = assertDoesNotThrow(() -> gateway.generateCopy(request()));
        assertTrue(response.getDegraded());
    }

    @Test
    void difyMockModeShouldNotTouchWebClient() {
        WebClient webClient = mock(WebClient.class);
        DifyClient client = new DifyClient(webClient, properties);
        String result = client.workflow("q", null);
        assertTrue(result.contains("[MOCK]"));
        verifyNoInteractions(webClient);
    }

    @Test
    void fastGptMockModeShouldNotTouchWebClient() {
        WebClient webClient = mock(WebClient.class);
        FastGPTClient client = new FastGPTClient(webClient, properties);
        String result = client.knowledgeSearch("q", null);
        assertTrue(result.contains("[MOCK]"));
        verifyNoInteractions(webClient);
    }

    @Test
    void vectorMockModeShouldReturnMockHit() {
        WebClient webClient = mock(WebClient.class);
        VectorStoreClient client = new VectorStoreClient(webClient, properties, mock(QdrantClient.class));
        assertTrue(client.search("q", 1).stream().anyMatch(h -> h.getText().contains("[MOCK]")));
        verifyNoInteractions(webClient);
    }

    @Test
    void nonMockWithEmptyKeyShouldReportUnhealthy() {
        properties.getProvider().setMockMode(false);
        DifyClient dify = new DifyClient(mock(WebClient.class), properties);
        FastGPTClient fastgpt = new FastGPTClient(mock(WebClient.class), properties);
        VectorStoreClient vector = new VectorStoreClient(mock(WebClient.class), properties, mock(QdrantClient.class));
        assertFalse(dify.health(), "空 Key 的 Dify 不应假健康");
        assertFalse(fastgpt.health(), "空 Key 的 FastGPT 不应假健康");
        assertTrue(vector.search("q", 1).isEmpty(), "空 datasetId 的向量召回应为空而非假数据");
    }

    @Test
    void nonMockRealCallWithEmptyKeyShouldThrowApiException() {
        properties.getProvider().setMockMode(false);
        properties.getDify().setBaseUrl("http://127.0.0.1:1/v1");
        properties.getDify().setTimeoutMs(300);
        DifyClient client = new DifyClient(WebClient.builder().build(), properties);
        assertThrows(ApiException.class, () -> client.workflow("q", null));
    }

    @Test
    void gatewayNonMockEmptyKeyShouldDegradeNotCrash() {
        properties.getProvider().setMockMode(false);
        properties.getDify().setBaseUrl("http://127.0.0.1:1/v1");
        properties.getDify().setTimeoutMs(300);
        DifyClient realDify = new DifyClient(WebClient.builder().build(), properties);
        AiGateway realGateway =
                new AiGateway(realDify, fastGPTClient, vectorStoreClient, aiCallLogService, properties,
                org.mockito.Mockito.mock(ModelClient.class), org.mockito.Mockito.mock(ProductLookupMapper.class));
        AiCopyResponse response = assertDoesNotThrow(() -> realGateway.generateCopy(request()));
        assertTrue(response.getDegraded());
        verify(aiCallLogService).asyncLog(argThat(log -> !log.getSuccess() && log.getFallback()));
    }

    private static AiCopyRequest request() {
        AiCopyRequest request = new AiCopyRequest();
        request.setSkuId(1001L);
        request.setType("title");
        return request;
    }
}
