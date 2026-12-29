package com.macro.mall.ai.gateway;

import com.macro.mall.ai.client.DifyClient;
import com.macro.mall.ai.client.ModelClient;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import com.macro.mall.ai.client.FastGPTClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.enums.FallbackEnum;
import com.macro.mall.ai.service.AiCallLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * mock-mode 下 provider 侧降级的可文档化触发路径：
 * question 含 __provider_down__ 时模拟 Provider 返回空文本，
 * 走 T02 既有 extractText 判空 → chatFallback → ai_call_log(fallback=1)。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiGatewayChatFallbackTest {

    @Mock
    private DifyClient difyClient;
    @Mock
    private FastGPTClient fastGPTClient;
    @Mock
    private VectorStoreClient vectorStoreClient;
    @Mock
    private AiCallLogService aiCallLogService;

    private AiGateway gateway;

    @BeforeEach
    void setUp() {
        AiProperties properties = new AiProperties();
        properties.getProvider().setMockMode(true);
        properties.getTimeout().setGatewayMs(2000);
        gateway = new AiGateway(difyClient, fastGPTClient, vectorStoreClient,
                aiCallLogService, properties,
                org.mockito.Mockito.mock(ModelClient.class), org.mockito.Mockito.mock(ProductLookupMapper.class));
        when(difyClient.chatMessages(anyString(), anyString()))
                .thenReturn("{\"data\":{\"outputs\":{\"answer\":\"[MOCK] 正常话术\"}}}");
    }

    @Test
    void mockProbeShouldTriggerProviderSideFallbackAndLogIt() {
        AiChatResponse response = gateway.chat(request("手机 __provider_down__"));

        assertTrue(response.getDegraded());
        assertEquals(FallbackEnum.KEYWORD_SEARCH.getCode(), response.getSource());
        assertEquals(FallbackEnum.KEYWORD_SEARCH.getCode(), response.getGatewaySource());
        assertEquals("local", response.getProvider());
        assertTrue(response.getAnswer().contains("切换"));
        verify(aiCallLogService).asyncLog(org.mockito.ArgumentMatchers.argThat(log ->
                "chat".equals(log.getModule()) && !log.getSuccess() && log.getFallback()));
    }

    @Test
    void normalMockQuestionShouldNotBeDegraded() {
        AiChatResponse response = gateway.chat(request("2000 元以内拍照手机"));

        assertFalse(response.getDegraded());
        assertEquals("provider", response.getSource());
        assertTrue(response.getAnswer().contains("[MOCK 智能导购]"));
    }

    private static AiChatRequest request(String question) {
        AiChatRequest request = new AiChatRequest();
        request.setMemberId(0L);
        request.setQuestion(question);
        request.setTopN(3);
        return request;
    }
}
