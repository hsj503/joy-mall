package com.macro.mall.portal.service.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.macro.mall.common.service.RedisService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 多级缓存测试：并发 miss 只 1 次回源、releaseLock 必被调用、异常 fail-open。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SeckillCacheServiceImplTest {

    @Mock
    private RedisService redisService;
    private Cache<String, Object> localCache;

    private SeckillCacheServiceImpl cacheService;

    @BeforeEach
    void setUp() {
        localCache = Caffeine.newBuilder().maximumSize(100)
                .expireAfterWrite(300, TimeUnit.SECONDS).build();
        cacheService = new SeckillCacheServiceImpl(redisService, localCache);
    }

    @Test
    void localHitSkipsDb() {
        when(redisService.get(anyString())).thenReturn(null);
        when(redisService.acquireLock(anyString(), anyString(), anyLong())).thenReturn(true);
        when(redisService.releaseLock(anyString(), anyString())).thenReturn(true);

        AtomicInteger loadCount = new AtomicInteger(0);
        Supplier<String> loader = () -> {
            loadCount.incrementAndGet();
            return "db-value";
        };

        // 第一个请求拿到锁，回源并写缓存
        String result1 = cacheService.getProductDetail(1L, String.class, loader);
        assertEquals("db-value", result1);
        assertEquals(1, loadCount.get());

        // 第二个请求 Caffeine 命中，不再回源
        String result2 = cacheService.getProductDetail(1L, String.class, loader);
        assertEquals("db-value", result2);
        assertEquals(1, loadCount.get());
    }

    @Test
    void releaseLockShouldAlwaysBeCalled() {
        when(redisService.get(anyString())).thenReturn(null);
        when(redisService.acquireLock(anyString(), anyString(), anyLong())).thenReturn(true);

        cacheService.getProductDetail(2L, String.class, () -> "value");

        verify(redisService, times(1)).releaseLock(anyString(), anyString());
    }

    @Test
    void acquireLockExceptionShouldFailOpen() {
        when(redisService.get(anyString())).thenReturn(null);
        when(redisService.acquireLock(anyString(), anyString(), anyLong()))
                .thenThrow(new RuntimeException("Redis down"));

        String result = cacheService.getProductDetail(3L, String.class, () -> "db-fallback");

        assertEquals("db-fallback", result);
        verify(redisService, never()).releaseLock(anyString(), anyString());
    }

    @Test
    void concurrentMissShouldOnlyLoadOnce() throws Exception {
        when(redisService.acquireLock(anyString(), anyString(), anyLong())).thenReturn(true);
        var pool = Executors.newFixedThreadPool(8);
        CountDownLatch ready = new CountDownLatch(8);
        AtomicInteger loads = new AtomicInteger();
        try {
            var futures = java.util.stream.IntStream.range(0, 8).mapToObj(i -> pool.submit(() -> {
                ready.countDown();
                assertTrue(ready.await(3, TimeUnit.SECONDS));
                return cacheService.getProductDetail(8L, Integer.class, loads::incrementAndGet);
            })).toList();
            for (var future : futures) {
                assertEquals(1, future.get(5, TimeUnit.SECONDS));
            }
            assertEquals(1, loads.get());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void cacheFaultsDoNotRepeatOrMaskDbWork() {
        when(redisService.acquireLock(anyString(), anyString(), anyLong())).thenReturn(true);
        doThrow(new IllegalStateException()).when(redisService).set(anyString(), any(), anyLong());
        when(redisService.releaseLock(anyString(), anyString())).thenThrow(new IllegalStateException());
        AtomicInteger loads = new AtomicInteger();
        assertEquals(1, cacheService.getProductDetail(9L, Integer.class, loads::incrementAndGet));
        assertThrows(IllegalArgumentException.class, () -> cacheService.getProductDetail(10L, Integer.class, () -> {
            loads.incrementAndGet();
            throw new IllegalArgumentException("db");
        }));
        assertEquals(2, loads.get());
    }
}
