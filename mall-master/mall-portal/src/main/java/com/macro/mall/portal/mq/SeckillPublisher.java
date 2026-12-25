package com.macro.mall.portal.mq;

import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Broker confirm alone also ACKs unroutable messages. Check the mandatory return first. */
@Component
public class SeckillPublisher {
    private final RabbitTemplate template;
    private final long timeoutMs;

    public SeckillPublisher(RabbitTemplate template,
                            @Value("${mall.seckill.confirm-timeout-ms:1500}") long timeoutMs) {
        this.template = template;
        this.timeoutMs = timeoutMs;
    }

    public void publish(String exchange, String route, String json) {
        CorrelationData correlation = new CorrelationData();
        try {
            template.convertAndSend(exchange, route, json, correlation);
        } catch (AmqpConnectException e) {
            throw new Undelivered("MQ 连接建立失败", e);
        }
        try {
            CorrelationData.Confirm confirm = correlation.getFuture().get(timeoutMs, TimeUnit.MILLISECONDS);
            if (correlation.getReturned() != null) {
                throw new Undelivered("MQ 无匹配路由: " + route, null);
            }
            // A channel shutdown can also generate a negative confirmation locally.
            if (!confirm.isAck()) {
                throw new IllegalStateException("MQ 未确认: " + confirm.getReason());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待 MQ 确认被中断", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("MQ 投递状态未知", e);
        }
    }

    /** Only definitive non-delivery permits releasing a reservation. */
    public static class Undelivered extends RuntimeException {
        public Undelivered(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
