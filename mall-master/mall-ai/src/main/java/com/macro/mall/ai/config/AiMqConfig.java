package com.macro.mall.ai.config;

import com.macro.mall.common.constant.MqConstant;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AI 调用日志 MQ 配置：交换机/队列/绑定与 JSON 消息转换器。
 * 命名复用 mall-common 的 MqConstant，不新增自定义协议。
 */
@Configuration
public class AiMqConfig {

    @Bean
    public DirectExchange aiLogExchange() {
        return new DirectExchange(MqConstant.AI_LOG_EXCHANGE, true, false);
    }

    @Bean
    public Queue aiLogQueue() {
        return new Queue(MqConstant.AI_LOG_QUEUE, true);
    }

    @Bean
    public Binding aiLogBinding(DirectExchange aiLogExchange, Queue aiLogQueue) {
        return BindingBuilder.bind(aiLogQueue).to(aiLogExchange).with(MqConstant.AI_LOG_ROUTING_KEY);
    }

    /**
     * 使用 JSON 转换器，使 AiCallLog 消息能被消费者还原为对象。
     */
    @Bean
    public MessageConverter aiLogMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
