package com.macro.mall.portal.service;

import java.util.function.Supplier;

/**
 * 秒杀库存缓存服务：预热库存到 Redis，并查询缓存中的库存状态。
 * 使用 T01 约定的 RedisKey，与 admin 端预热写入同一 key。
 */
public interface SeckillCacheService {

    /** 活动上架时预热库存 */
    void warmUpStock(Long activityId, Integer stock);

    /** 读取 Redis 中的剩余库存，未预热返回 null */
    Integer getStock(Long activityId);

    /** 库存 key 是否存在 */
    boolean isWarmedUp(Long activityId);

    /** 清理库存 key */
    void clearStock(Long activityId);

    /**
     * 商品静态描述三级读：Caffeine → Redis → 互斥锁 + DB。
     * Redis/acquireLock 抛异常时 fail-open 读（LOGGER.warn 后直接 dbLoader.get()）。
     */
    <T> T getProductDetail(Long productId, Class<T> type, Supplier<T> dbLoader);

    /** 活动详情三级读 */
    <T> T getActivityDetail(Long activityId, Class<T> type, Supplier<T> dbLoader);

    /** 失效商品详情缓存（Caffeine + Redis） */
    void evictProductDetail(Long productId);
}
