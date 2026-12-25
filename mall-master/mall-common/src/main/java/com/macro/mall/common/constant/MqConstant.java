package com.macro.mall.common.constant;

/**
 * RabbitMQ 交换机、队列与 routingKey 统一约定。
 * 延迟关单采用 TTL + 死信交换机方案，不依赖 rabbitmq_delayed_message_exchange 插件。
 * 设计文档约定见 docs/design-ab.md §7.5。
 */
public final class MqConstant {

    /** 秒杀下单直连交换机 */
    public static final String SECKILL_EXCHANGE = "mall.seckill.exchange";
    /** 秒杀下单 routingKey */
    public static final String SECKILL_ORDER_ROUTING_KEY = "seckill.order";
    /** 秒杀下单队列 */
    public static final String SECKILL_ORDER_QUEUE = "mall.seckill.order.queue";

    /** 延迟交换机（TTL + DLX） */
    public static final String ORDER_DELAY_EXCHANGE = "mall.order.delay.exchange";
    /** 延迟关单 routingKey（投递到延迟队列） */
    public static final String ORDER_DELAY_ROUTING_KEY = "order.delay";
    /** 延迟队列：消息在此等待 TTL 到期后转投死信 */
    public static final String ORDER_DELAY_QUEUE = "mall.order.delay.queue";
    /** 死信 routingKey（TTL 到期后死信投递到此 key） */
    public static final String ORDER_CLOSE_ROUTING_KEY = "order.close";
    /** 死信队列：超时未支付关单 */
    public static final String ORDER_CLOSE_QUEUE = "mall.order.close.queue";
    /** 订单延迟投递 TTL：15min（默认值，实际由 mall.order.close.delay-ms 配置注入） */
    public static final int ORDER_CLOSE_DELAY_MS = 15 * 60 * 1000;

    /** ES 同步直连交换机 */
    public static final String ES_SYNC_EXCHANGE = "mall.es.sync.exchange";
    /** ES 同步 routingKey */
    public static final String ES_SYNC_ROUTING_KEY = "es.sync";
    /** ES 同步队列 */
    public static final String ES_SYNC_QUEUE = "mall.es.sync.queue";
    /** ES 同步失败重试 routingKey */
    public static final String ES_RETRY_ROUTING_KEY = "es.retry";
    /** ES 同步失败重试队列 */
    public static final String ES_RETRY_QUEUE = "mall.es.retry.queue";
    /** ES 重试延迟 TTL：30s */
    public static final int ES_RETRY_DELAY_MS = 30_000;
    /** ES 重试最大次数 */
    public static final int ES_RETRY_MAX_TIMES = 3;

    /** AI 调用日志交换机 */
    public static final String AI_LOG_EXCHANGE = "mall.ai.log.exchange";
    /** AI 调用日志 routingKey */
    public static final String AI_LOG_ROUTING_KEY = "ai.log";
    /** AI 调用日志队列名，由设计文档 §7.5 的 mall.ai.log.exchange 推导 */
    public static final String AI_LOG_QUEUE = "mall.ai.log.queue";

    private MqConstant() {
    }
}
