package com.macro.mall.ai.gateway;

import com.macro.mall.ai.client.DifyClient;
import com.macro.mall.ai.client.ModelClient;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import com.macro.mall.ai.client.FastGPTClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.AiCopyRequest;
import com.macro.mall.ai.domain.AiCopyResponse;
import com.macro.mall.ai.enums.ProviderEnum;
import com.macro.mall.ai.service.AiCallLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 验证 AiGateway 的 mock 正常链路、Provider 异常降级、超时降级与调用日志埋点。
 */
@ExtendWith(MockitoExtension.class)
class AiGatewayTest {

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
    void mockModeShouldReturnCopyAndLogSuccess() {
        when(difyClient.workflow(anyString(), any()))
                .thenReturn("{\"data\":{\"outputs\":{\"answer\":\"[MOCK] 文案\"}}}");

        AiCopyResponse response = gateway.generateCopy(request());

        assertFalse(response.getDegraded());
        assertEquals("[MOCK] 文案", response.getText());
        assertEquals("mock", response.getProvider());
        assertEquals("provider", response.getSource());
        verify(aiCallLogService).asyncLog(argThat(log ->
                log.getSuccess() && !log.getFallback() && "copy".equals(log.getModule())));
    }

    @Test
    void providerExceptionShouldFallbackWithoutThrowingAndLogFailure() {
        when(difyClient.workflow(anyString(), any())).thenThrow(new RuntimeException("provider down"));

        AiCopyResponse response = gateway.generateCopy(request());

        assertTrue(response.getDegraded());
        assertEquals("", response.getText());
        assertEquals("local", response.getProvider());
        assertEquals("empty_result", response.getSource());
        verify(aiCallLogService).asyncLog(argThat(log ->
                !log.getSuccess() && log.getFallback() && log.getErrorMsg() != null
                        && log.getCostMs() != null));
    }

    @Test
    void providerTimeoutShouldFallbackWithoutThrowing() {
        properties.getTimeout().setGatewayMs(60);
        when(difyClient.workflow(anyString(), any())).thenAnswer(invocation -> {
            Thread.sleep(400L);
            return "{\"answer\":\"too late\"}";
        });

        AiCopyResponse response = gateway.generateCopy(request());

        assertTrue(response.getDegraded());
        assertTrue(response.getText().isEmpty());
        verify(aiCallLogService).asyncLog(argThat(log ->
                log.getFallback() && !log.getSuccess() && log.getErrorMsg() != null));
    }

    @Test
    void mockModeHealthShouldBeAvailable() {
        assertTrue(gateway.health(ProviderEnum.DIFY));
        assertTrue(gateway.health(ProviderEnum.FASTGPT));
    }

    private static AiCopyRequest request() {
        AiCopyRequest request = new AiCopyRequest();
        request.setSkuId(1001L);
        request.setType("title");
        return request;
    }
}
