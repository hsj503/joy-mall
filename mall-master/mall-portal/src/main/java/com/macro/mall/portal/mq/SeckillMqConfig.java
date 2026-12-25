package com.macro.mall.portal.mq;

import com.macro.mall.common.constant.MqConstant;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.annotation.EnableRetry;

/**
 * 秒杀下单 MQ 配置：命名全部复用 mall-common 的 MqConstant。
 * 不改动工程已有的订单取消交换机/队列配置。
 * T05: 新增延迟关单 TTL+DLX 拓扑，与原版 oms_order 的 mall.order.direct* 完全隔离。
 */
@Configuration
@EnableRetry
public class SeckillMqConfig {

    @Bean
    public DirectExchange seckillExchange() {
        return new DirectExchange(MqConstant.SECKILL_EXCHANGE, true, false);
    }

    @Bean
    public Queue seckillOrderQueue() {
        return new Queue(MqConstant.SECKILL_ORDER_QUEUE, true);
    }

    @Bean
    public Binding seckillOrderBinding(DirectExchange seckillExchange, Queue seckillOrderQueue) {
        return BindingBuilder.bind(seckillOrderQueue).to(seckillExchange)
                .with(MqConstant.SECKILL_ORDER_ROUTING_KEY);
    }

    // ===== T05: 延迟关单 TTL + DLX 拓扑 =====

    @Bean
    public DirectExchange orderDelayExchange() {
        return new DirectExchange(MqConstant.ORDER_DELAY_EXCHANGE, true, false);
    }

    @Bean
    public Queue orderDelayQueue(@Value("${mall.order.close.delay-ms:900000}") int delayMs) {
        return QueueBuilder.durable(MqConstant.ORDER_DELAY_QUEUE)
                .withArgument("x-message-ttl", delayMs)
                .withArgument("x-dead-letter-exchange", MqConstant.ORDER_DELAY_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", MqConstant.ORDER_CLOSE_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue orderCloseQueue() {
        return new Queue(MqConstant.ORDER_CLOSE_QUEUE, true);
    }

    @Bean
    public Binding orderDelayBinding(DirectExchange orderDelayExchange, Queue orderDelayQueue) {
        return BindingBuilder.bind(orderDelayQueue).to(orderDelayExchange)
                .with(MqConstant.ORDER_DELAY_ROUTING_KEY);
    }

    @Bean
    public Binding orderCloseBinding(DirectExchange orderDelayExchange, Queue orderCloseQueue) {
        return BindingBuilder.bind(orderCloseQueue).to(orderDelayExchange)
                .with(MqConstant.ORDER_CLOSE_ROUTING_KEY);
    }
}
