package com.macro.mall.portal.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.MqConstant;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.redis.LuaScriptLoader;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.portal.domain.AiCallLog;
import com.macro.mall.portal.domain.OrderCloseMessage;
import com.macro.mall.portal.domain.SeckillOrder;
import com.macro.mall.portal.mapper.AiCallLogMapper;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.Collections;

/**
 * 延迟关单消费者：消费死信消息，CAS 关单 + 回补库存。
 * 拓扑：ORDER_DELAY_QUEUE（TTL 到期）→ 死信 → ORDER_CLOSE_QUEUE → 本 Consumer。
 * CAS 保证只有 status IN (0,1) 的订单才会被关单，已支付/已关闭/已失败不重复关单。
 * 回补库存用 seckill_restock.lua（Lua 原子），不用裸 incr（兼容 Jackson 带引号值）。
 * DB 置 3 但 Redis 回补失败时写 ai_call_log(module=seckill, fallback=1) + LOGGER.error，由对账兜底。
 */
@Component
public class OrderCloseConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(OrderCloseConsumer.class);

    private final SeckillOrderMapper orderMapper;
    private final RedisService redisService;
    private final LuaScriptLoader luaScriptLoader;
    private final AiCallLogMapper aiCallLogMapper;
    private final ObjectMapper objectMapper;

    public OrderCloseConsumer(SeckillOrderMapper orderMapper, RedisService redisService,
                               LuaScriptLoader luaScriptLoader, AiCallLogMapper aiCallLogMapper,
                               ObjectMapper objectMapper) {
        this.orderMapper = orderMapper;
        this.redisService = redisService;
        this.luaScriptLoader = luaScriptLoader;
        this.aiCallLogMapper = aiCallLogMapper;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(queues = MqConstant.ORDER_CLOSE_QUEUE)
    public void consume(String message) {
        if (message == null || message.trim().isEmpty()) {
            LOGGER.warn("收到空的关单消息，忽略");
            return;
        }
        OrderCloseMessage closeMsg;
        try {
            closeMsg = objectMapper.readValue(message, OrderCloseMessage.class);
        } catch (Exception e) {
            LOGGER.error("关单消息解析失败，忽略该消息", e);
            return;
        }
        if (closeMsg.getOrderNo() == null || closeMsg.getActivityId() == null) {
            LOGGER.warn("关单消息字段不完整，忽略 message={}", message);
            return;
        }

        LOGGER.info("收到关单消息 orderNo={} activityId={}", closeMsg.getOrderNo(), closeMsg.getActivityId());

        // 先查订单，确认存在
        SeckillOrder order = orderMapper.selectByOrderNo(closeMsg.getOrderNo());
        if (order == null) {
            LOGGER.warn("关单订单不存在 orderNo={}，忽略", closeMsg.getOrderNo());
            return;
        }

        // CAS 关单：只有 status IN (0,1) 才置为 3
        int affected = orderMapper.closeIfUnpaid(closeMsg.getOrderNo());
        if (affected != 1) {
            LOGGER.info("订单已支付/已关闭/已失败，跳过关单 orderNo={} status={}",
                    closeMsg.getOrderNo(), order.getStatus());
            return;
        }

        LOGGER.info("关单成功 orderNo={} activityId={}", closeMsg.getOrderNo(), closeMsg.getActivityId());

        // CAS 成功后回补库存（用 Lua 原子脚本，兼容 Jackson 带引号值）
        try {
            String script = luaScriptLoader.getScript(LuaScriptLoader.SECKILL_RESTOCK);
            Object result = redisService.executeLua(script,
                    Collections.singletonList(RedisKey.seckillStock(closeMsg.getActivityId())), 1);
            LOGGER.info("库存回补成功 orderNo={} activityId={} newStock={}",
                    closeMsg.getOrderNo(), closeMsg.getActivityId(), result);
        } catch (Exception e) {
            // DB 已置 3 但 Redis 回补失败：写 ai_call_log + LOGGER.error，由对账兜底
            LOGGER.error("关单后 Redis 库存回补失败 orderNo={} activityId={}，由对账兜底",
                    closeMsg.getOrderNo(), closeMsg.getActivityId(), e);
            try {
                AiCallLog log = AiCallLog.builder()
                        .module("seckill")
                        .provider("local")
                        .apiPath("/portal/seckill/order")
                        .success(false)
                        .fallback(true)
                        .errorMsg("Redis库存回补失败: " + e.getMessage())
                        .build();
                aiCallLogMapper.insert(log);
            } catch (Exception logEx) {
                LOGGER.error("写入 ai_call_log 失败 orderNo={}", closeMsg.getOrderNo(), logEx);
            }
        }
    }
}
