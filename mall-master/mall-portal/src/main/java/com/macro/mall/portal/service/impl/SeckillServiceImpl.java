package com.macro.mall.portal.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.annotation.Idempotent;
import com.macro.mall.common.constant.AiErrorCode;
import com.macro.mall.common.constant.MqConstant;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.common.redis.LuaScriptLoader;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.portal.domain.SeckillActivity;
import com.macro.mall.portal.domain.SeckillOrder;
import com.macro.mall.portal.domain.SeckillOrderMessage;
import com.macro.mall.portal.domain.SeckillResult;
import com.macro.mall.portal.mapper.SeckillActivityMapper;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import com.macro.mall.portal.mq.SeckillPublisher;
import com.macro.mall.portal.service.SeckillCacheService;
import com.macro.mall.portal.service.SeckillService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * 秒杀核心实现。
 *
 * <p>必须使用 T01 的 seckill_deduct.lua 做原子预扣，返回码映射 S0001~S0004；
 * 确认 MQ 未送达时原子回补，确认状态不明时保留预扣待对账；
 * @Idempotent 由 T01 切面提供 10s token 防重复点击。</p>
 */
@Service
public class SeckillServiceImpl implements SeckillService {

    private static final Logger LOGGER = LoggerFactory.getLogger(SeckillServiceImpl.class);

    private final SeckillActivityMapper activityMapper;
    private final SeckillOrderMapper orderMapper;
    private final RedisService redisService;
    private final LuaScriptLoader luaScriptLoader;
    private final SeckillPublisher publisher;
    private final ObjectMapper objectMapper;
    private final SeckillCacheService cacheService;

    public SeckillServiceImpl(SeckillActivityMapper activityMapper, SeckillOrderMapper orderMapper,
                              RedisService redisService, LuaScriptLoader luaScriptLoader,
                              SeckillPublisher publisher, ObjectMapper objectMapper,
                              SeckillCacheService cacheService) {
        this.activityMapper = activityMapper;
        this.orderMapper = orderMapper;
        this.redisService = redisService;
        this.luaScriptLoader = luaScriptLoader;
        this.publisher = publisher;
        this.objectMapper = objectMapper;
        this.cacheService = cacheService;
    }

    @Override
    @Idempotent(module = "seckill", expire = 10, message = "请勿重复下单")
    public Long seckill(Long activityId, Long memberId) {
        if (activityId == null || memberId == null) {
            throw fail(AiErrorCode.SECKILL_NOT_IN_WINDOW, "活动ID或会员ID为空");
        }
        SeckillActivity activity = activityMapper.selectById(activityId);
        if (activity == null) {
            throw fail(AiErrorCode.SECKILL_NOT_IN_WINDOW, "秒杀活动不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        Integer status = activity.getStatus();
        if (status == null || (status != 0 && status != 1)
                || activity.getStartTime() == null || activity.getEndTime() == null
                || now.isBefore(activity.getStartTime()) || now.isAfter(activity.getEndTime())) {
            throw fail(AiErrorCode.SECKILL_NOT_IN_WINDOW, "活动未开始或已结束");
        }

        String stockKey = RedisKey.seckillStock(activityId);
        String userKey = RedisKey.seckillUser(activityId, memberId);
        String script = luaScriptLoader.getScript(LuaScriptLoader.SECKILL_DEDUCT);
        // ARGV[1]=memberId，ARGV[2]=预扣数量；与 T01 Lua 约定一致
        Object luaResult = redisService.executeLua(script, Arrays.asList(stockKey, userKey),
                String.valueOf(memberId), 1);
        int code = parseLuaResult(luaResult);
        if (code != 1) {
            throw mapLuaFailure(code);
        }

        SeckillOrderMessage message = new SeckillOrderMessage(activityId, memberId, activity.getSkuId(),
                buildOrderNo(), activity.getSeckillPrice());
        try {
            // 发送 JSON 字符串，避免改动工程既有 MQ 消息转换器
            publisher.publish(MqConstant.SECKILL_EXCHANGE, MqConstant.SECKILL_ORDER_ROUTING_KEY,
                    objectMapper.writeValueAsString(message));
        } catch (JsonProcessingException | SeckillPublisher.Undelivered e) {
            LOGGER.error("下单消息未送达 orderNo={}", message.getOrderNo(), e);
            cancelReservation(stockKey, userKey, memberId);
            throw fail(AiErrorCode.SECKILL_QUEUE_FAILED, "下单排队失败，请稍后重试");
        } catch (RuntimeException e) {
            LOGGER.error("下单投递状态未知，保留预扣待对账 activityId={} memberId={} orderNo={}",
                    activityId, memberId, message.getOrderNo(), e);
            throw fail(AiErrorCode.SECKILL_QUEUE_FAILED, "下单状态待确认，请查询订单结果");
        }
        // 订单 id 由 MQ 消费者异步生成，返回 0L 表示排队中
        return 0L;
    }

    private void cancelReservation(String stockKey, String userKey, Long memberId) {
        try {
            String rollback = luaScriptLoader.getScript(LuaScriptLoader.SECKILL_CANCEL_RESERVATION);
            Object result = redisService.executeLua(rollback, Arrays.asList(stockKey, userKey),
                    String.valueOf(memberId));
            if (!Long.valueOf(1).equals(result)) {
                LOGGER.error("预扣回补未执行，需对账 stockKey={} memberId={} result={}", stockKey, memberId, result);
            }
        } catch (RuntimeException e) {
            LOGGER.error("预扣回补失败，需对账 stockKey={} memberId={}", stockKey, memberId, e);
        }
    }

    @Override
    public SeckillResult queryResult(Long activityId, Long memberId) {
        if (activityId == null || memberId == null) {
            return new SeckillResult(0, null);
        }
        SeckillOrder order = orderMapper.selectByActivityAndMember(activityId, memberId);
        if (order == null) {
            return new SeckillResult(0, null);
        }
        return new SeckillResult(order.getStatus(), order.getOrderNo());
    }

    @Override
    public List<SeckillActivity> listActivities() {
        List<SeckillActivity> activities = activityMapper.listAvailable();
        for (SeckillActivity activity : activities) {
            Integer cachedStock = cacheService.getStock(activity.getId());
            if (cachedStock != null) {
                activity.setStock(cachedStock);
            }
        }
        return activities;
    }

    /** Lua 返回码映射：1=成功；0=售罄；-1=重复；-2=未预热；-3=参数非法 */
    private ApiException mapLuaFailure(int code) {
        switch (code) {
            case 0:
                return fail(AiErrorCode.SECKILL_SOLD_OUT, "秒杀商品已抢完");
            case -1:
                return fail(AiErrorCode.SECKILL_DUPLICATE, "请勿重复下单");
            case -2:
                return fail(AiErrorCode.SECKILL_NOT_IN_WINDOW, "秒杀活动尚未预热库存");
            case -3:
                return fail(AiErrorCode.SECKILL_NOT_IN_WINDOW, "秒杀参数非法");
            default:
                return fail(AiErrorCode.SECKILL_SOLD_OUT, "秒杀预扣失败");
        }
    }

    private static ApiException fail(AiErrorCode errorCode, String message) {
        return new ApiException(AiErrorCode.custom(errorCode.getCode(), message));
    }

    private static int parseLuaResult(Object result) {
        if (result instanceof Number) {
            return ((Number) result).intValue();
        }
        if (result instanceof String) {
            try {
                return Integer.parseInt(((String) result).trim());
            } catch (NumberFormatException ignored) {
                return -3;
            }
        }
        return -3;
    }

    private static String buildOrderNo() {
        return "SK" + System.currentTimeMillis()
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
