package com.macro.mall.search.mq;

import com.macro.mall.common.constant.MqConstant;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * ES 异步同步 MQ 配置：esSyncExchange / esSyncQueue / esRetryQueue。
 * MQ 配置不下沉到 mall-common（会被所有模块重复声明 → PRECONDITION_FAILED）。
 */
@Configuration
public class SearchMqConfig {

    @Bean
    public DirectExchange esSyncExchange() {
        return new DirectExchange(MqConstant.ES_SYNC_EXCHANGE, true, false);
    }

    @Bean
    public Queue esSyncQueue() {
        return new Queue(MqConstant.ES_SYNC_QUEUE, true);
    }

    @Bean
    public Queue esRetryQueue() {
        return QueueBuilder.durable(MqConstant.ES_RETRY_QUEUE)
                .withArgument("x-message-ttl", MqConstant.ES_RETRY_DELAY_MS)
                .withArgument("x-dead-letter-exchange", MqConstant.ES_SYNC_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", MqConstant.ES_SYNC_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding esSyncBinding(DirectExchange esSyncExchange, Queue esSyncQueue) {
        return BindingBuilder.bind(esSyncQueue).to(esSyncExchange)
                .with(MqConstant.ES_SYNC_ROUTING_KEY);
    }

    @Bean
    public Binding esRetryBinding(DirectExchange esSyncExchange, Queue esRetryQueue) {
        return BindingBuilder.bind(esRetryQueue).to(esSyncExchange)
                .with(MqConstant.ES_RETRY_ROUTING_KEY);
    }
}
