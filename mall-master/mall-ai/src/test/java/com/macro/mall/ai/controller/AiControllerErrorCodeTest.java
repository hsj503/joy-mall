package com.macro.mall.ai.controller;

import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.domain.AiFeedbackRequest;
import com.macro.mall.ai.domain.HybridSearchRequest;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.service.AiChatService;
import com.macro.mall.ai.service.AiFeedbackService;
import com.macro.mall.ai.service.HybridSearchService;
import com.macro.mall.common.api.CommonResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 双轨错误码在 Controller 入口的可达性测试：
 * 空 question → A0004/10004；反馈参数非法 → A0005/10005；
 * 真正写入失败才 → A0006/10006；GET/POST 空 keyword 行为一致。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiControllerErrorCodeTest {

    @Mock
    private AiChatService aiChatService;
    @Mock
    private AiFeedbackService aiFeedbackService;
    @Mock
    private HybridSearchService hybridSearchService;

    private AiChatController chatController;
    private AiFeedbackController feedbackController;
    private AiSearchController searchController;

    @BeforeEach
    void setUp() {
        chatController = new AiChatController(aiChatService);
        feedbackController = new AiFeedbackController(aiFeedbackService);
        searchController = new AiSearchController(hybridSearchService);
        when(aiFeedbackService.validate(any())).thenReturn(null);
        when(aiFeedbackService.record(any())).thenReturn(true);
    }

    @Test
    void blankQuestionShouldReturnDualTrackCode10004() {
        assertQuestionError(null);
        assertQuestionError(question(""));
        assertQuestionError(question("   "));
        verify(aiChatService, never()).chat(any());
    }

    @Test
    void validQuestionShouldStillReachService() {
        when(aiChatService.chat(any())).thenReturn(new AiChatResponse());

        CommonResult<AiChatResponse> result = chatController.chat(question("手机"));

        assertEquals(200L, result.getCode());
        verify(aiChatService).chat(any());
    }

    @Test
    void invalidFeedbackShouldReturnDualTrackCode10005() {
        when(aiFeedbackService.validate(any())).thenReturn("action必须为 view/cart/buy");

        CommonResult<Boolean> result = feedbackController.feedback(feedback("click", 1001L, null));

        assertEquals(10005L, result.getCode());
        assertTrue(result.getMessage().contains("A0005"));
        verify(aiFeedbackService, never()).record(any());
    }

    @Test
    void scoreOutOfRangeShouldReturnCode10005() {
        when(aiFeedbackService.validate(any())).thenReturn("score必须在0~1之间");

        CommonResult<Boolean> result = feedbackController.feedback(
                feedback("view", 1001L, new BigDecimal("9.999")));

        assertEquals(10005L, result.getCode());
    }

    @Test
    void realWriteFailureShouldReturnCode10006() {
        when(aiFeedbackService.record(any())).thenReturn(false);

        CommonResult<Boolean> result = feedbackController.feedback(feedback("view", 1001L, null));

        assertEquals(10006L, result.getCode());
        assertTrue(result.getMessage().contains("A0006"));
    }

    @Test
    void validFeedbackShouldSucceed() {
        CommonResult<Boolean> result = feedbackController.feedback(feedback("view", 1001L, null));

        assertEquals(200L, result.getCode());
        assertEquals(true, result.getData());
    }

    @Test
    void getAndPostBlankKeywordShouldBehaveIdentically() {
        when(hybridSearchService.search(anyString(), anyInt(), anyInt()))
                .thenReturn(new HybridSearchResult());

        CommonResult<HybridSearchResult> getResult = searchController.hybridByGet("  ", 20, 60);
        CommonResult<HybridSearchResult> postResult = searchController.hybridByPost(blankRequest());

        assertEquals(getResult.getCode(), postResult.getCode());
        assertEquals(getResult.getMessage(), postResult.getMessage());
        assertTrue(getResult.getMessage().contains("keyword不能为空"));
        verify(hybridSearchService, never()).search(anyString(), anyInt(), anyInt());
    }

    private void assertQuestionError(AiChatRequest request) {
        CommonResult<AiChatResponse> result = chatController.chat(request);
        assertEquals(10004L, result.getCode());
        assertTrue(result.getMessage().contains("A0004"));
    }

    private static AiChatRequest question(String text) {
        AiChatRequest request = new AiChatRequest();
        request.setQuestion(text);
        return request;
    }

    private static HybridSearchRequest blankRequest() {
        HybridSearchRequest request = new HybridSearchRequest();
        request.setKeyword(" ");
        return request;
    }

    private static AiFeedbackRequest feedback(String action, Long skuId, BigDecimal score) {
        AiFeedbackRequest request = new AiFeedbackRequest();
        request.setAction(action);
        request.setSkuId(skuId);
        request.setScore(score);
        return request;
    }
}
