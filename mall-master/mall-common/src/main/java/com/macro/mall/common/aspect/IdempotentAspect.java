package com.macro.mall.common.aspect;

import com.macro.mall.common.annotation.Idempotent;
import com.macro.mall.common.api.ResultCode;
import com.macro.mall.common.constant.AiErrorCode;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.common.util.RequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;

/**
 * 基于 Redis SET NX EX 的幂等切面。
 * 重复请求直接拦截；Redis 不可用时拒绝请求（秒杀链路不允许无幂等保护放行）；
 * 业务方法抛异常时释放 token，避免一次失败导致后续重试永久被拦截。
 */
@Aspect
@Component
@Order(10)
public class IdempotentAspect {

    private static final Logger LOGGER = LoggerFactory.getLogger(IdempotentAspect.class);
    private static final String DEFAULT_MODULE = "seckill";
    private static final int MAX_TOKEN_LENGTH = 128;

    private final RedisService redisService;

    public IdempotentAspect(RedisService redisService) {
        this.redisService = redisService;
    }

    /**
     * 在方法调用前抢占幂等 token。
     *
     * @param joinPoint  被拦截方法
     * @param idempotent 方法上的幂等注解
     * @return 原方法返回值
     * @throws Throwable 原方法异常或幂等异常
     */
    @Around("@annotation(idempotent)")
    public Object around(ProceedingJoinPoint joinPoint, Idempotent idempotent) throws Throwable {
        String module = idempotent.module() == null || idempotent.module().trim().isEmpty()
                ? DEFAULT_MODULE : idempotent.module().trim();
        String token = resolveToken(joinPoint);
        String key = RedisKey.idempotent(module, token);

        boolean acquired;
        try {
            Boolean result = redisService.setNxEx(key, token, idempotent.expire());
            acquired = Boolean.TRUE.equals(result);
        } catch (Exception e) {
            LOGGER.error("幂等校验不可用，拒绝请求 key={}", key, e);
            throw new ApiException(AiErrorCode.custom(ResultCode.FAILED.getCode(),
                    "幂等校验服务暂时不可用，请稍后重试"));
        }
        if (!acquired) {
            throw new ApiException(AiErrorCode.custom(AiErrorCode.SECKILL_DUPLICATE.getCode(),
                    idempotent.message()));
        }

        try {
            return joinPoint.proceed();
        } catch (Throwable e) {
            try {
                redisService.del(key);
            } catch (Exception delException) {
                LOGGER.warn("释放幂等token失败 key={}", key, delException);
            }
            throw e;
        }
    }

    private static String resolveToken(ProceedingJoinPoint joinPoint) {
        HttpServletRequest request = currentRequest();
        if (request != null) {
            String token = firstNonBlank(request.getHeader("Idempotent-Token"),
                    request.getParameter("token"), request.getParameter("idempotentToken"));
            if (token != null) {
                return sanitize(token);
            }
        }
        StringBuilder content = new StringBuilder(joinPoint.getSignature().toLongString());
        content.append('|').append(Arrays.deepToString(joinPoint.getArgs()));
        if (request != null) {
            String ip = RequestUtil.getRequestIp(request);
            content.append('|').append(ip == null ? "unknown" : ip);
        }
        return UUID.nameUUIDFromBytes(content.toString().getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static HttpServletRequest currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes) {
            return ((ServletRequestAttributes) attributes).getRequest();
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return null;
    }

    private static String sanitize(String value) {
        String safe = value.trim().replaceAll("[^A-Za-z0-9_.:-]", "_");
        return safe.length() > MAX_TOKEN_LENGTH ? safe.substring(0, MAX_TOKEN_LENGTH) : safe;
    }
}
