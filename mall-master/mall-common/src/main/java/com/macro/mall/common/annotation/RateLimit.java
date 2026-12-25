package com.macro.mall.common.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 限流注解：由 RateLimitAspect 基于 Lua 脚本在 Redis 中实现固定窗口计数。
 * 默认 key 维度为 AI 用户级限流（mall:ai:ratelimit:{memberId}）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RateLimit {

    /**
     * 业务模块维度，空字符串或 "ai" 时使用 AI 用户级限流 key；
     * 其他值生成 mall:{key}:ratelimit:{用户标识}。
     */
    String key() default "";

    /** 时间窗口内允许的最大请求数 */
    int limit() default 10;

    /** 时间窗口长度，单位秒 */
    int window() default 60;

    /** 触发限流时返回给前端的提示 */
    String message() default "操作过于频繁，请稍后再试";
}
