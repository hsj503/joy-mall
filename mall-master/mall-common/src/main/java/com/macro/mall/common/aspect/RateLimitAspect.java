package com.macro.mall.common.aspect;

import com.macro.mall.common.annotation.RateLimit;
import com.macro.mall.common.constant.AiErrorCode;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.common.redis.LuaScriptLoader;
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

import java.util.Collections;

/**
 * 基于 Redis Lua 的固定窗口限流切面。
 * Redis 故障时放行并告警，避免增强能力拖垮核心交易链路（docs/design-ab.md §7.3）。
 */
@Aspect
@Component
@Order(20)
public class RateLimitAspect {

    private static final Logger LOGGER = LoggerFactory.getLogger(RateLimitAspect.class);
    private static final String AI_MODULE = "ai";
    private static final int MAX_IDENTIFIER_LENGTH = 128;

    private final RedisService redisService;
    private final LuaScriptLoader luaScriptLoader;

    public RateLimitAspect(RedisService redisService, LuaScriptLoader luaScriptLoader) {
        this.redisService = redisService;
        this.luaScriptLoader = luaScriptLoader;
    }

    /**
     * 在方法调用前执行 Lua 计数，超限直接抛出业务异常。
     *
     * @param joinPoint 被拦截方法
     * @param rateLimit 方法上的限流注解
     * @return 原方法返回值
     * @throws Throwable 原方法异常或限流异常
     */
    @Around("@annotation(rateLimit)")
    public Object around(ProceedingJoinPoint joinPoint, RateLimit rateLimit) throws Throwable {
        String identifier = resolveIdentifier();
        String key = buildKey(rateLimit.key(), identifier);
        String script = luaScriptLoader.getScript(LuaScriptLoader.RATE_LIMIT);
        try {
            Object result = redisService.executeLua(script, Collections.singletonList(key),
                    rateLimit.limit(), rateLimit.window());
            if (!isAllowed(result)) {
                throw new ApiException(AiErrorCode.custom(AiErrorCode.RATE_LIMITED.getCode(), rateLimit.message()));
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.warn("限流组件不可用，本次请求放行 key={}", key, e);
        }
        return joinPoint.proceed();
    }

    private static String buildKey(String module, String identifier) {
        if (module == null || module.trim().isEmpty() || AI_MODULE.equals(module.trim())) {
            return RedisKey.aiRateLimit(identifier);
        }
        return RedisKey.moduleRateLimit(module.trim(), identifier);
    }

    private static boolean isAllowed(Object result) {
        if (result instanceof Number) {
            return ((Number) result).intValue() == 1;
        }
        if (result instanceof String) {
            return "1".equals(((String) result).trim());
        }
        return false;
    }

    private static String resolveIdentifier() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes)) {
            return "anonymous";
        }
        HttpServletRequest request = ((ServletRequestAttributes) attributes).getRequest();
        String memberId = firstNonBlank(request.getHeader("X-Member-Id"),
                request.getHeader("X-User-Id"), request.getParameter("memberId"));
        if (memberId == null) {
            String ip = RequestUtil.getRequestIp(request);
            memberId = ip == null ? "anonymous" : ip;
        }
        return sanitize(memberId);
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
        return safe.length() > MAX_IDENTIFIER_LENGTH ? safe.substring(0, MAX_IDENTIFIER_LENGTH) : safe;
    }
}
