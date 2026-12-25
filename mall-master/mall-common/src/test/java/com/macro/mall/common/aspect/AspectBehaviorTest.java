package com.macro.mall.common.aspect;

import com.macro.mall.common.annotation.Idempotent;
import com.macro.mall.common.annotation.RateLimit;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.common.redis.LuaScriptLoader;
import com.macro.mall.common.service.RedisService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T01 QA 验证：限流/幂等切面在 Redis 故障、超限、业务异常时的行为符合设计约定。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AspectBehaviorTest {

    @Mock
    private RedisService redisService;
    @Mock
    private LuaScriptLoader luaScriptLoader;
    @Mock
    private ProceedingJoinPoint joinPoint;
    @Mock
    private Signature signature;

    private RateLimitAspect rateLimitAspect;
    private IdempotentAspect idempotentAspect;
    private RateLimit rateLimit;
    private Idempotent idempotent;

    static class AnnotatedMethods {
        @RateLimit(limit = 2, window = 60, message = "too fast")
        public void limited() {
        }

        @Idempotent(module = "seckill", expire = 10, message = "duplicate")
        public void idem() {
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        rateLimitAspect = new RateLimitAspect(redisService, luaScriptLoader);
        idempotentAspect = new IdempotentAspect(redisService);
        rateLimit = AnnotatedMethods.class.getMethod("limited").getAnnotation(RateLimit.class);
        idempotent = AnnotatedMethods.class.getMethod("idem").getAnnotation(Idempotent.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.toLongString()).thenReturn("void AnnotatedMethods.idem()");
        when(joinPoint.getArgs()).thenReturn(new Object[]{"arg1"});
        when(luaScriptLoader.getScript(anyString())).thenReturn("-- rate limit script --");
    }

    @Test
    void rateLimitRedisFailureShouldFailOpen() throws Throwable {
        when(redisService.executeLua(anyString(), anyList(), any(), any()))
                .thenThrow(new RuntimeException("redis down"));
        assertDoesNotThrow(() -> rateLimitAspect.around(joinPoint, rateLimit));
        verify(joinPoint).proceed();
    }

    @Test
    void rateLimitOverLimitShouldRejectWithoutProceed() throws Throwable {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(0L);
        assertThrows(ApiException.class, () -> rateLimitAspect.around(joinPoint, rateLimit));
        verify(joinPoint, never()).proceed();
    }

    @Test
    void rateLimitAllowedShouldProceed() throws Throwable {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(1L);
        assertDoesNotThrow(() -> rateLimitAspect.around(joinPoint, rateLimit));
        verify(joinPoint).proceed();
    }

    @Test
    void idempotentRedisFailureShouldFailClose() throws Throwable {
        when(redisService.setNxEx(anyString(), anyString(), anyLong()))
                .thenThrow(new RuntimeException("redis down"));
        assertThrows(ApiException.class, () -> idempotentAspect.around(joinPoint, idempotent));
        verify(joinPoint, never()).proceed();
    }

    @Test
    void idempotentDuplicateShouldReject() throws Throwable {
        when(redisService.setNxEx(anyString(), anyString(), anyLong())).thenReturn(false);
        assertThrows(ApiException.class, () -> idempotentAspect.around(joinPoint, idempotent));
        verify(joinPoint, never()).proceed();
        verify(redisService, never()).del(anyString());
    }

    @Test
    void idempotentShouldReleaseTokenOnBusinessException() throws Throwable {
        when(redisService.setNxEx(anyString(), anyString(), anyLong())).thenReturn(true);
        doThrow(new IllegalStateException("business failure")).when(joinPoint).proceed();
        assertThrows(IllegalStateException.class, () -> idempotentAspect.around(joinPoint, idempotent));
        verify(redisService).del(anyString());
    }

    @Test
    void idempotentShouldKeepTokenOnSuccess() throws Throwable {
        when(redisService.setNxEx(anyString(), anyString(), anyLong())).thenReturn(true);
        when(joinPoint.proceed()).thenReturn("ok");
        assertDoesNotThrow(() -> idempotentAspect.around(joinPoint, idempotent));
        verify(redisService, never()).del(anyString());
    }
}
