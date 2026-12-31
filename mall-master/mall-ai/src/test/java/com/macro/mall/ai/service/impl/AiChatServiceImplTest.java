package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.domain.AiChatMessage;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.domain.AiChatSession;
import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.gateway.AiGateway;
import com.macro.mall.ai.mapper.AiChatMessageMapper;
import com.macro.mall.ai.mapper.AiChatSessionMapper;
import com.macro.mall.ai.service.HybridSearchService;
import com.macro.mall.ai.service.HelpCenter;
import com.macro.mall.common.constant.AiErrorCode;
import com.macro.mall.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * T03 智能导购编排单元测试：mock 正常链路、网关降级透传、
 * 会话创建/续接与消息持久化、上下文追问、持久化故障隔离。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiChatServiceImplTest {

    @Mock
    private AiGateway aiGateway;
    @Mock
    private HybridSearchService hybridSearchService;
    @Mock
    private AiChatSessionMapper aiChatSessionMapper;
    @Mock
    private AiChatMessageMapper aiChatMessageMapper;

    private AiChatServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AiChatServiceImpl(aiGateway, hybridSearchService,
                aiChatSessionMapper, aiChatMessageMapper, org.mockito.Mockito.mock(HelpCenter.class));
        when(aiChatMessageMapper.listBySessionId(anyLong())).thenReturn(Collections.emptyList());
        when(aiGateway.chat(any())).thenReturn(gatewayResponse(false));
        when(hybridSearchService.search(anyString(), anyInt(), anyInt()))
                .thenReturn(hybridResult(false, "both"));
    }

    @Test
    void normalChatShouldCreateSessionPersistBothMessagesAndReturnItems() {
        when(aiChatSessionMapper.insert(any(AiChatSession.class))).thenAnswer(invocation -> {
            AiChatSession session = invocation.getArgument(0);
            session.setId(77L);
            return 1;
        });

        AiChatResponse response = service.chat(request(null, "2000 元以内拍照手机", 3));

        assertEquals(77L, response.getSessionId());
        assertFalse(response.getDegraded());
        assertEquals("both", response.getSource());
        assertEquals("mock", response.getProvider());
        assertEquals(2, response.getItems().size());
        assertEquals(1001L, response.getItems().get(0).getSkuId());
        assertNotNull(response.getRequestId());
        assertFalse(response.getRequestId().isEmpty());

        verify(aiChatSessionMapper, times(1)).insert(any(AiChatSession.class));
        ArgumentCaptor<AiChatMessage> captor = ArgumentCaptor.forClass(AiChatMessage.class);
        verify(aiChatMessageMapper, times(2)).insert(captor.capture());
        assertEquals("user", captor.getAllValues().get(0).getRole());
        assertEquals("2000 元以内拍照手机", captor.getAllValues().get(0).getContent());
        assertEquals("assistant", captor.getAllValues().get(1).getRole());
        assertTrue(captor.getAllValues().get(1).getSkuIds().contains("1001"));
    }

    @Test
    void newSessionShouldNotReadAnyHistory() {
        when(aiChatSessionMapper.insert(any(AiChatSession.class))).thenAnswer(call -> {
            call.getArgument(0, AiChatSession.class).setId(78L);
            return 1;
        });

        AiChatResponse response = service.chat(request(null, "再便宜点", 3));

        assertEquals(78L, response.getSessionId());
        verify(hybridSearchService).search("再便宜点", 3, 60);
        verify(aiChatMessageMapper, times(2)).insert(any(AiChatMessage.class));
        verifyNoMoreInteractions(aiChatMessageMapper);
    }

    @Test
    void independentQuestionInExistingSessionShouldNotReadAnyHistory() {
        when(aiChatSessionMapper.selectById(55L)).thenReturn(existingSession());
        String question = "推荐一款适合长途旅行使用的拍照手机";

        service.chat(request(55L, question, 3));

        verify(hybridSearchService).search(question, 3, 60);
        verify(aiChatMessageMapper, times(2)).insert(any(AiChatMessage.class));
        verifyNoMoreInteractions(aiChatMessageMapper);
    }

    @Test
    void gatewayDegradedShouldPropagateDegradedAndFallbackSource() {
        when(aiGateway.chat(any())).thenReturn(gatewayResponse(true));

        AiChatResponse response = service.chat(request(null, "拍照手机", 3));

        assertTrue(response.getDegraded());
        assertTrue(response.getSource().startsWith("keyword_search"));
        assertEquals("local", response.getProvider());
        assertEquals("keyword_search", response.getGatewaySource());
        assertFalse(response.getItems().isEmpty(), "网关降级仍要返回混合检索商品卡");
        assertTrue(response.getAnswer().contains("降级"));
    }

    @Test
    void hybridDegradedShouldAlsoMarkResponseDegraded() {
        when(hybridSearchService.search(anyString(), anyInt(), anyInt()))
                .thenReturn(hybridResult(true, "vector"));

        AiChatResponse response = service.chat(request(null, "手机", 3));

        assertTrue(response.getDegraded());
        assertEquals("vector", response.getSearchSource());
    }

    @Test
    void existingSessionShouldBeReusedWithoutCreatingNewOne() {
        when(aiChatSessionMapper.selectById(55L)).thenReturn(existingSession());

        AiChatResponse response = service.chat(request(55L, "还有别的吗", 3));

        assertEquals(55L, response.getSessionId());
        verify(aiChatSessionMapper, never()).insert(any(AiChatSession.class));
    }

    @Test
    void followUpQuestionShouldCombinePreviousUserQuestionIntoSearchKeyword() {
        when(aiChatSessionMapper.selectById(55L)).thenReturn(existingSession());

        when(aiChatMessageMapper.latestUserQuestion(55L)).thenReturn("  2000 元以内拍照手机  ");

        service.chat(request(55L, "再便宜点", 3));

        verify(hybridSearchService).search("2000 元以内拍照手机 再便宜点", 3, 60);
        var messages = inOrder(aiChatMessageMapper);
        messages.verify(aiChatMessageMapper).latestUserQuestion(55L);
        messages.verify(aiChatMessageMapper, times(2)).insert(any(AiChatMessage.class));
        verify(aiChatMessageMapper, never()).listBySessionId(anyLong());
    }

    @Test
    void repeatedQuestionShouldNotDuplicateTheSearchTerms() {
        when(aiChatSessionMapper.selectById(55L)).thenReturn(existingSession());
        when(aiChatMessageMapper.latestUserQuestion(55L)).thenReturn(" 手机 ");

        service.chat(request(55L, "手机", 3));

        verify(hybridSearchService).search("手机", 3, 60);
    }

    @Test
    void failedContextReadShouldSearchWithTheCurrentQuestion() {
        when(aiChatSessionMapper.selectById(55L)).thenReturn(existingSession());
        when(aiChatMessageMapper.latestUserQuestion(55L)).thenThrow(new RuntimeException("db down"));

        AiChatResponse response = service.chat(request(55L, "再便宜点", 3));

        verify(aiChatMessageMapper).latestUserQuestion(55L);
        verify(hybridSearchService).search("再便宜点", 3, 60);
        assertEquals(2, response.getItems().size());
    }

    @Test
    void persistenceFailureShouldNotBreakChatResponse() {
        when(aiChatSessionMapper.insert(any(AiChatSession.class)))
                .thenThrow(new RuntimeException("db down"));
        when(aiChatMessageMapper.insert(any(AiChatMessage.class)))
                .thenThrow(new RuntimeException("db down"));

        AiChatResponse response = assertDoesNotThrow(() -> service.chat(request(null, "手机", 3)));

        assertEquals(0L, response.getSessionId());
        assertEquals(2, response.getItems().size());
        assertFalse(response.getDegraded());
    }

    @Test
    void gatewayExceptionShouldStillReturnRecommendations() {
        when(aiGateway.chat(any())).thenThrow(new RuntimeException("gateway down"));

        AiChatResponse response = assertDoesNotThrow(() -> service.chat(request(null, "手机", 3)));

        assertTrue(response.getDegraded());
        assertEquals("local", response.getProvider());
        assertEquals(2, response.getItems().size());
    }

    @Test
    void rateLimitApiExceptionShouldBeRethrownInsteadOfSwallowed() {
        when(aiGateway.chat(any())).thenThrow(new ApiException(AiErrorCode.RATE_LIMITED));

        ApiException thrown = assertThrows(ApiException.class,
                () -> service.chat(request(null, "手机", 3)));

        assertEquals(10003L, thrown.getErrorCode().getCode());
    }

    @Test
    void shoppingFailureCannotReplaceTheRequestWithHotProducts() {
        doThrow(new RuntimeException("search down")).when(hybridSearchService)
                .search(anyString(), anyInt(), anyInt());
        AiChatResponse response = service.chat(request(null, "手机", 3));
        assertTrue(response.getItems().isEmpty());
        assertEquals("empty_result", response.getSearchSource());
        verify(hybridSearchService, never()).search(eq(""), anyInt(), anyInt());
    }

    @Test
    void browsingExceptionShouldDegradeToKeywordSearchRecall() {
        doThrow(new RuntimeException("search down")).when(hybridSearchService)
                .search(anyString(), anyInt(), anyInt());
        doReturn(hybridResult(true, "keyword_search")).when(hybridSearchService)
                .search(eq(""), anyInt(), anyInt());

        AiChatResponse response = assertDoesNotThrow(() -> service.chat(request(null, "随便看看", 3)));

        assertTrue(response.getDegraded());
        assertEquals("keyword_search", response.getSource());
        assertEquals("keyword_search", response.getSearchSource());
        assertEquals(2, response.getItems().size(), "降级后仍要返回商品卡");
    }

    @Test
    void hybridExceptionWithFailedRecallShouldFallbackToEmptyResult() {
        doThrow(new RuntimeException("search down")).when(hybridSearchService)
                .search(anyString(), anyInt(), anyInt());

        AiChatResponse response = assertDoesNotThrow(() -> service.chat(request(null, "手机", 3)));

        assertTrue(response.getDegraded());
        assertEquals("empty_result", response.getSource());
        assertTrue(response.getItems().isEmpty());
    }

    private static AiChatSession existingSession() {
        AiChatSession session = new AiChatSession();
        session.setId(55L);
        session.setMemberId(1L);
        return session;
    }

    private static AiChatRequest request(Long sessionId, String question, Integer topN) {
        AiChatRequest request = new AiChatRequest();
        request.setSessionId(sessionId);
        request.setQuestion(question);
        request.setTopN(topN);
        request.setMemberId(1L);
        return request;
    }

    private static AiChatResponse gatewayResponse(boolean degraded) {
        AiChatResponse response = new AiChatResponse();
        if (degraded) {
            response.setAnswer("AI 导购服务暂时不可用，已为您切换为关键词 + 语义混合检索结果。");
            response.setDegraded(true);
            response.setSource("keyword_search");
            response.setProvider("local");
            response.setGatewaySource("keyword_search");
        } else {
            response.setAnswer("[MOCK 智能导购] 为您筛选了以下商品。");
            response.setDegraded(false);
            response.setSource("provider");
            response.setProvider("mock");
            response.setGatewaySource("provider");
        }
        return response;
    }

    private static HybridSearchResult hybridResult(boolean degraded, String source) {
        HybridSearchResult result = new HybridSearchResult();
        result.setDegraded(degraded);
        result.setSource(source);
        result.setRequestId("req-001");
        result.setItems(Arrays.asList(
                HybridItem.builder().skuId(1001L).score(0.032D).source("both")
                        .name("拍照手机A").reason("双路命中").build(),
                HybridItem.builder().skuId(1002L).score(0.016D).source("es")
                        .name("拍照手机B").reason("关键词命中").build()));
        return result;
    }
}
