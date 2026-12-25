package com.macro.mall.common.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 幂等注解：由 IdempotentAspect 使用 Redis SET NX EX 拦截重复提交。
 * 默认用于秒杀下单（mall:seckill:idem:{token}），业务异常时自动释放 token。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Idempotent {

    /** Redis key 中的模块段，默认 seckill */
    String module() default "seckill";

    /** token 过期时间，单位秒 */
    int expire() default 10;

    /** 重复提交时返回给前端的提示 */
    String message() default "请勿重复提交，请稍后再试";
}
