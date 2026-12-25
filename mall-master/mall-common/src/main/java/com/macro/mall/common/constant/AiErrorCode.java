package com.macro.mall.common.constant;

import com.macro.mall.common.api.IErrorCode;

import java.util.Optional;

/**
 * AI 线与秒杀线统一业务异常码。
 *
 * <p>设计文档使用 A0001/S0001 这类字母业务码；工程现有 CommonResult.code 为 long、
 * IErrorCode.getCode() 也返回 long，因此这里同时保留两者：{@code bizCode} 为设计文档原始码，
 * {@code code} 为传输用数字码（A 段 10001+，S 段 20001+），前端可按 bizCode 精确识别。</p>
 */
public enum AiErrorCode implements IErrorCode {
    /** AI Provider 不可用/超时，触发降级 */
    AI_PROVIDER_UNAVAILABLE("A0001", 10001L, "AI服务暂时不可用"),
    /** AI 输出 schema 校验失败，降级为关键词搜索 */
    AI_SCHEMA_INVALID("A0002", 10002L, "AI返回结果校验失败"),
    /** 触发限流 */
    RATE_LIMITED("A0003", 10003L, "操作过于频繁，请稍后再试"),
    /** 秒杀已抢完 */
    SECKILL_SOLD_OUT("S0001", 20001L, "秒杀商品已抢完"),
    /** 重复下单，幂等拦截 */
    SECKILL_DUPLICATE("S0002", 20002L, "请勿重复下单"),
    /** 活动未开始/已结束 */
    SECKILL_NOT_IN_WINDOW("S0003", 20003L, "活动未开始或已结束"),
    /** MQ 投递失败，可重试 */
    SECKILL_QUEUE_FAILED("S0004", 20004L, "下单排队失败，请稍后重试"),
    /** T03：导购问题为空/非法，前端提示补全 */
    AI_CHAT_QUESTION_EMPTY("A0004", 10004L, "导购问题不能为空"),
    /** T03：检索反馈参数非法（action 不在 view/cart/buy 内） */
    AI_FEEDBACK_INVALID("A0005", 10005L, "反馈参数不合法"),
    /** T03：检索反馈写入失败，可重试 */
    AI_FEEDBACK_FAILED("A0006", 10006L, "反馈写入失败，请稍后重试");

    /** 设计文档中的字母业务码 */
    private final String bizCode;
    /** CommonResult 传输使用的数字码 */
    private final long code;
    private final String message;

    AiErrorCode(String bizCode, long code, String message) {
        this.bizCode = bizCode;
        this.code = code;
        this.message = message;
    }

    public String getBizCode() {
        return bizCode;
    }

    @Override
    public long getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    /**
     * 按设计文档的字母业务码查找异常码。
     *
     * @param bizCode 例如 A0001、S0002
     * @return 匹配的异常码，不存在时为空
     */
    public static Optional<AiErrorCode> fromBizCode(String bizCode) {
        if (bizCode == null) {
            return Optional.empty();
        }
        for (AiErrorCode errorCode : values()) {
            if (errorCode.bizCode.equalsIgnoreCase(bizCode.trim())) {
                return Optional.of(errorCode);
            }
        }
        return Optional.empty();
    }

    /**
     * 构造带自定义提示信息的异常码，供限流/幂等切面按注解 message 返回。
     *
     * @param code    数字码，取自本枚举
     * @param message 实际返回给前端的提示
     * @return 不可变异常码实例
     */
    public static IErrorCode custom(long code, String message) {
        return new SimpleErrorCode(code, message);
    }

    /** 轻量异常码实现，避免为每个动态提示新增枚举值 */
    private static final class SimpleErrorCode implements IErrorCode {
        private final long code;
        private final String message;

        private SimpleErrorCode(long code, String message) {
            this.code = code;
            this.message = message;
        }

        @Override
        public long getCode() {
            return code;
        }

        @Override
        public String getMessage() {
            return message;
        }
    }
}
