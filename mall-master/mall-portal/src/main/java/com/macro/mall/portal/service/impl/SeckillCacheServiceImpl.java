package com.macro.mall.portal.service.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.portal.service.SeckillCacheService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 秒杀库存缓存实现。T01 Lua 已兼容纯数字与带引号库存值，
 * 这里以 Integer 写入，保证 Redis 中保持标准数字字符串。
 * T05: 新增商品/活动详情三级读（Caffeine → Redis → 互斥锁 + DB）。
 */
@Service
public class SeckillCacheServiceImpl implements SeckillCacheService {

    private static final Logger LOGGER = LoggerFactory.getLogger(SeckillCacheServiceImpl.class);

    private final RedisService redisService;
    private final Cache<String, Object> productDetailLocalCache;

    @Value("${mall.cache.product-detail.ttl-seconds:300}")
    private long productDetailTtlSeconds;
    @Value("${mall.cache.product-detail.lock-expire-seconds:10}")
    private long lockExpireSeconds;

    public SeckillCacheServiceImpl(RedisService redisService, Cache<String, Object> productDetailLocalCache) {
        this.redisService = redisService;
        this.productDetailLocalCache = productDetailLocalCache;
    }

    @Override
    public void warmUpStock(Long activityId, Integer stock) {
        if (activityId == null || stock == null || stock < 0) {
            return;
        }
        redisService.set(RedisKey.seckillStock(activityId), stock);
    }

    @Override
    public Integer getStock(Long activityId) {
        if (activityId == null) {
            return null;
        }
        Object value = redisService.get(RedisKey.seckillStock(activityId));
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof String) {
            try {
                return Integer.valueOf(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    @Override
    public boolean isWarmedUp(Long activityId) {
        return getStock(activityId) != null;
    }

    @Override
    public void clearStock(Long activityId) {
        if (activityId != null) {
            redisService.del(RedisKey.seckillStock(activityId));
        }
    }

    @Override
    public <T> T getProductDetail(Long productId, Class<T> type, Supplier<T> dbLoader) {
        return productId == null ? null : cached(RedisKey.productDetail(productId), type, dbLoader);
    }

    @Override
    public <T> T getActivityDetail(Long activityId, Class<T> type, Supplier<T> dbLoader) {
        return activityId == null ? null : cached("mall:seckill:activity:" + activityId, type, dbLoader);
    }

    private <T> T cached(String key, Class<T> type, Supplier<T> loader) {
        if (type == null || loader == null) {
            return null;
        }
        // Caffeine 按 key 合并同一 JVM 的并发 miss。
        return type.cast(productDetailLocalCache.get(key, ignored -> loadShared(key, type, loader)));
    }

    private <T> T loadShared(String key, Class<T> type, Supplier<T> loader) {
        String lockKey = key + ":lock";
        String owner = UUID.randomUUID().toString();
        boolean locked = false;
        try {
            Object hit = redisService.get(key);
            if (type.isInstance(hit)) {
                return type.cast(hit);
            }
            locked = Boolean.TRUE.equals(redisService.acquireLock(lockKey, owner, lockExpireSeconds));
            if (!locked) {
                // 另一节点正在回源，短暂等待后再查；超时后直接读库。
                for (int i = 0; i < 3; i++) {
                    Thread.sleep(20);
                    hit = redisService.get(key);
                    if (type.isInstance(hit)) {
                        return type.cast(hit);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            LOGGER.warn("Redis 读取或加锁失败 key={}", key, e);
        }
        return locked ? loadUnderLock(key, lockKey, owner, type, loader) : loader.get();
    }

    private <T> T loadUnderLock(String key, String lockKey, String owner, Class<T> type, Supplier<T> loader) {
        try {
            try {
                Object hit = redisService.get(key);
                if (type.isInstance(hit)) {
                    return type.cast(hit);
                }
            } catch (RuntimeException e) {
                LOGGER.warn("Redis 二次读取失败 key={}", key, e);
            }
            T value = loader.get();
            if (value != null) {
                try {
                    redisService.set(key, value, productDetailTtlSeconds + (long) (Math.random() * 30));
                } catch (RuntimeException e) {
                    LOGGER.warn("Redis 写入失败 key={}", key, e);
                }
            }
            return value;
        } finally {
            try {
                redisService.releaseLock(lockKey, owner);
            } catch (RuntimeException e) {
                LOGGER.warn("Redis 解锁失败，等待过期 key={}", lockKey, e);
            }
        }
    }

    @Override
    public void evictProductDetail(Long productId) {
        if (productId != null) {
            String key = RedisKey.productDetail(productId);
            productDetailLocalCache.invalidate(key);
            redisService.del(key);
        }
    }
}
