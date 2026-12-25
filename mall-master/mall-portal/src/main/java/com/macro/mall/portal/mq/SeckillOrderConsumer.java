package com.macro.mall.portal.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.MqConstant;
import com.macro.mall.portal.domain.SeckillOrder;
import com.macro.mall.portal.domain.SeckillOrderMessage;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 秒杀下单消息消费者：异步落 seckill_order，状态置为待支付(1)。
 * 幂等靠 uk_activity_member 唯一索引 + INSERT IGNORE，重复消息不会重复落库。
 * T05: 落库成功(inserted==1)后才投递延迟关单消息；重复消息(inserted==0)不投。
 */
@Component
public class SeckillOrderConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(SeckillOrderConsumer.class);

    private final SeckillOrderMapper orderMapper;
    private final ObjectMapper objectMapper;
    private final SeckillPublisher publisher;

    public SeckillOrderConsumer(SeckillOrderMapper orderMapper, ObjectMapper objectMapper,
                                SeckillPublisher publisher) {
        this.orderMapper = orderMapper;
        this.objectMapper = objectMapper;
        this.publisher = publisher;
    }

    /**
     * 消费 JSON 消息体。
     *
     * @param message JSON 字符串
     */
    @RabbitListener(queues = MqConstant.SECKILL_ORDER_QUEUE,
            concurrency = "${mall.seckill.order-consumers:1}")
    @Retryable(maxAttempts = 3, backoff = @Backoff(delay = 250, multiplier = 2))
    @Transactional
    public void consume(String message) {
        if (message == null || message.trim().isEmpty()) {
            LOGGER.warn("收到空的秒杀下单消息，忽略");
            return;
        }
        SeckillOrderMessage orderMessage;
        try {
            orderMessage = objectMapper.readValue(message, SeckillOrderMessage.class);
        } catch (Exception e) {
            LOGGER.error("秒杀消息解析失败，忽略该消息", e);
            return;
        }
        if (orderMessage == null || orderMessage.getActivityId() == null || orderMessage.getMemberId() == null
                || orderMessage.getOrderNo() == null) {
            LOGGER.warn("秒杀消息字段不完整，忽略 message={}", message);
            return;
        }

        SeckillOrder order = new SeckillOrder();
        order.setActivityId(orderMessage.getActivityId());
        order.setMemberId(orderMessage.getMemberId());
        order.setSkuId(orderMessage.getSkuId());
        order.setOrderNo(orderMessage.getOrderNo());
        order.setSeckillPrice(orderMessage.getSeckillPrice());
        // 1=待支付；延迟关单(T05)会把超时订单改为已关闭
        order.setStatus(1);

        int inserted = orderMapper.insertIgnore(order);
        if (inserted != 1) {
            LOGGER.info("重复秒杀消息已忽略 activityId={} memberId={}",
                    orderMessage.getActivityId(), orderMessage.getMemberId());
            return;
        }

        // 未获确认时回滚本次 INSERT，重试耗尽后交回 RabbitMQ 重投。
        // 重复的关单消息由 closeIfUnpaid CAS 消化。
        publisher.publish(MqConstant.ORDER_DELAY_EXCHANGE, MqConstant.ORDER_DELAY_ROUTING_KEY, message);
        LOGGER.info("延迟关单消息已确认 orderNo={}", order.getOrderNo());
    }
}
