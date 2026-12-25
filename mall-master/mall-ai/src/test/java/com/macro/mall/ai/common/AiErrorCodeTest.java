package com.macro.mall.ai.common;

import com.macro.mall.common.constant.AiErrorCode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T03 新增异常码必须沿用 AiErrorCode 双轨模式：
 * bizCode 为设计文档字母码（A0004~/S0001~），code 为 CommonResult 传输用数字码（10001+/20001+）。
 */
class AiErrorCodeTest {

    @Test
    void t03ErrorCodesShouldCarryBothBizCodeAndNumericCode() {
        assertEquals("A0004", AiErrorCode.AI_CHAT_QUESTION_EMPTY.getBizCode());
        assertEquals(10004L, AiErrorCode.AI_CHAT_QUESTION_EMPTY.getCode());
        assertEquals("A0005", AiErrorCode.AI_FEEDBACK_INVALID.getBizCode());
        assertEquals(10005L, AiErrorCode.AI_FEEDBACK_INVALID.getCode());
        assertEquals("A0006", AiErrorCode.AI_FEEDBACK_FAILED.getBizCode());
        assertEquals(10006L, AiErrorCode.AI_FEEDBACK_FAILED.getCode());
    }

    @Test
    void t03ErrorCodesShouldBeResolvableByBizCode() {
        assertEquals(AiErrorCode.AI_CHAT_QUESTION_EMPTY,
                AiErrorCode.fromBizCode("a0004").orElseThrow());
        assertEquals(AiErrorCode.AI_FEEDBACK_INVALID,
                AiErrorCode.fromBizCode(" A0005 ").orElseThrow());
        assertEquals(AiErrorCode.AI_FEEDBACK_FAILED,
                AiErrorCode.fromBizCode("A0006").orElseThrow());
    }

    @Test
    void allCodesShouldStayInsideTheirDesignatedNumericSegments() {
        for (AiErrorCode errorCode : AiErrorCode.values()) {
            long code = errorCode.getCode();
            if (errorCode.getBizCode().startsWith("A")) {
                assertTrue(code >= 10001L && code < 20000L,
                        "A 段字母码必须映射到 10001+ 数字码: " + errorCode.getBizCode());
            } else {
                assertTrue(code >= 20001L && code < 30000L,
                        "S 段字母码必须映射到 20001+ 数字码: " + errorCode.getBizCode());
            }
        }
    }
}
