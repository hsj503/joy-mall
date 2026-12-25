package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.domain.AiFeedbackRequest;
import com.macro.mall.ai.domain.AiSearchFeedback;
import com.macro.mall.ai.mapper.AiSearchFeedbackMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * T03 检索反馈写入单元测试：合法行为落库、非法 action 拒绝、
 * 空参数与落库故障隔离、按 requestId 查询。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiFeedbackServiceImplTest {

    @Mock
    private AiSearchFeedbackMapper aiSearchFeedbackMapper;

    private AiFeedbackServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AiFeedbackServiceImpl(aiSearchFeedbackMapper);
    }

    @Test
    void validViewFeedbackShouldBeInsertedWithNormalizedFields() {
        when(aiSearchFeedbackMapper.insert(any(AiSearchFeedback.class))).thenReturn(1);
        AiFeedbackRequest request = request("VIEW", 1001L);
        request.setKeyword("2000 元以内拍照手机");
        request.setRequestId("req-001");
        request.setScore(new BigDecimal("0.900"));

        assertTrue(service.record(request));

        ArgumentCaptor<AiSearchFeedback> captor = ArgumentCaptor.forClass(AiSearchFeedback.class);
        verify(aiSearchFeedbackMapper).insert(captor.capture());
        AiSearchFeedback saved = captor.getValue();
        assertEquals("view", saved.getAction());
        assertEquals(1001L, saved.getSkuId());
        assertEquals("req-001", saved.getRequestId());
        assertEquals("2000 元以内拍照手机", saved.getKeyword());
        assertEquals(new BigDecimal("0.900"), saved.getScore());
        assertEquals(0L, saved.getMemberId(), "匿名访客 memberId 归一化为 0");
    }

    @Test
    void cartAndBuyActionsShouldBeAccepted() {
        when(aiSearchFeedbackMapper.insert(any(AiSearchFeedback.class))).thenReturn(1);

        assertTrue(service.record(request("cart", 1002L)));
        assertTrue(service.record(request("buy", 1003L)));
    }

    @Test
    void invalidParamsShouldBeRejectedByValidateBeforePersist() {
        assertEquals("请求体不能为空", service.validate(null));
        assertEquals("skuId不能为空", service.validate(request("view", null)));
        assertEquals("action不能为空", service.validate(request("  ", 1001L)));
        assertEquals("action必须为 view/cart/buy", service.validate(request("click", 1001L)));
        verifyNoInteractions(aiSearchFeedbackMapper);
    }

    @Test
    void scoreOutOfRangeShouldBeRejectedByValidate() {
        AiFeedbackRequest tooHigh = request("view", 1001L);
        tooHigh.setScore(new BigDecimal("1.500"));
        AiFeedbackRequest negative = request("view", 1001L);
        negative.setScore(new BigDecimal("-0.100"));

        assertEquals("score必须在0~1之间", service.validate(tooHigh));
        assertEquals("score必须在0~1之间", service.validate(negative));
        assertEquals(null, service.validate(request("view", 1001L)));
        verifyNoInteractions(aiSearchFeedbackMapper);
    }

    @Test
    void mapperFailureShouldReturnFalseNotThrow() {
        when(aiSearchFeedbackMapper.insert(any(AiSearchFeedback.class)))
                .thenThrow(new RuntimeException("db down"));

        assertFalse(assertDoesNotThrow(() -> service.record(request("view", 1001L))));
    }

    @Test
    void insertZeroRowsShouldReturnFalse() {
        when(aiSearchFeedbackMapper.insert(any(AiSearchFeedback.class))).thenReturn(0);
        assertFalse(service.record(request("view", 1001L)));
    }

    @Test
    void listByRequestIdShouldReturnMappedRows() {
        AiSearchFeedback row = new AiSearchFeedback();
        row.setSkuId(1001L);
        when(aiSearchFeedbackMapper.listByRequestId(anyString()))
                .thenReturn(Collections.singletonList(row));

        assertEquals(1, service.listByRequestId("req-001").size());
        assertTrue(service.listByRequestId(" ").isEmpty());
    }

    private static AiFeedbackRequest request(String action, Long skuId) {
        AiFeedbackRequest request = new AiFeedbackRequest();
        request.setAction(action);
        request.setSkuId(skuId);
        request.setKeyword("手机");
        request.setRequestId("req-001");
        return request;
    }
}
