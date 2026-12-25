package com.macro.mall.common.constant;

/**
 * Redis Key 与默认过期时间统一约定。
 * 所有 key 统一使用 mall: 前缀，避免与既有 ums:/oms: 等业务 key 冲突。
 * 设计文档约定见 docs/design-ab.md §7.4。
 */
public final class RedisKey {

    /** 全局前缀 */
    public static final String PREFIX = "mall:";

    /** 会话上下文短缓存 */
    public static final String AI_SESSION_KEY = PREFIX + "ai:session:%d";
    /** 用户级 AI 限流 */
    public static final String AI_RATE_LIMIT_KEY = PREFIX + "ai:ratelimit:%s";
    /** 秒杀库存预扣 */
    public static final String SECKILL_STOCK_KEY = PREFIX + "seckill:stock:%d";
    /** 幂等 token */
    public static final String SECKILL_IDEM_KEY = PREFIX + "seckill:idem:%s";
    /** 秒杀用户去重集合 */
    public static final String SECKILL_USER_KEY = PREFIX + "seckill:user:%d:%d";
    /** 秒杀分布式锁 */
    public static final String SECKILL_LOCK_KEY = PREFIX + "seckill:lock:%d";
    /** 商品详情缓存 */
    public static final String PRODUCT_DETAIL_KEY = PREFIX + "product:detail:%d";
    /** 排队结果缓存 */
    public static final String SECKILL_RESULT_KEY = PREFIX + "seckill:result:%s";
    /** 对账结果共享 key（portal 写、admin 读） */
    public static final String RECONCILE_LAST_KEY = PREFIX + "seckill:reconcile:last";

    /** 会话缓存 30min */
    public static final long AI_SESSION_TTL_SECONDS = 30L * 60L;
    /** AI 限流窗口 60s */
    public static final long AI_RATE_LIMIT_WINDOW_SECONDS = 60L;
    /** 幂等 token 10s */
    public static final long SECKILL_IDEM_TTL_SECONDS = 10L;
    /** 商品详情缓存 5min */
    public static final long PRODUCT_DETAIL_TTL_SECONDS = 5L * 60L;
    /** 排队结果缓存 30min */
    public static final long SECKILL_RESULT_TTL_SECONDS = 30L * 60L;
    /** 对账结果共享 1h */
    public static final long RECONCILE_LAST_TTL_SECONDS = 3600L;

    private RedisKey() {
    }

    public static String aiSession(long sessionId) {
        return String.format(AI_SESSION_KEY, sessionId);
    }

    public static String aiRateLimit(Object memberId) {
        return String.format(AI_RATE_LIMIT_KEY, String.valueOf(memberId));
    }

    /** 非 AI 模块限流: mall:{module}:ratelimit:{identifier} */
    public static String moduleRateLimit(String module, Object identifier) {
        return PREFIX + module + ":ratelimit:" + identifier;
    }

    public static String seckillStock(long activityId) {
        return String.format(SECKILL_STOCK_KEY, activityId);
    }

    public static String seckillIdem(String token) {
        return String.format(SECKILL_IDEM_KEY, token);
    }

    public static String seckillUser(long activityId, long memberId) {
        return String.format(SECKILL_USER_KEY, activityId, memberId);
    }

    public static String seckillLock(long activityId) {
        return String.format(SECKILL_LOCK_KEY, activityId);
    }

    public static String productDetail(long skuId) {
        return String.format(PRODUCT_DETAIL_KEY, skuId);
    }

    public static String seckillResult(String orderNo) {
        return String.format(SECKILL_RESULT_KEY, orderNo);
    }

    /** 通用幂等 key: mall:{module}:idem:{token} */
    public static String idempotent(String module, String token) {
        return PREFIX + module + ":idem:" + token;
    }
}
