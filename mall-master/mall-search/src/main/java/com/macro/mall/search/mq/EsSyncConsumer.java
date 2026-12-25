package com.macro.mall.search.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.MqConstant;
import com.macro.mall.search.service.EsProductService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * ES 异步同步消费者：消费 MQ 消息，更新 ES 索引。
 * UPSERT → esProductService.create(id)；DELETE → esProductService.delete(id)。
 * 失败 → 发 es.retry（retryCount+1），超过 ES_RETRY_MAX_TIMES 丢弃 + 告警。
 */
@Component
public class EsSyncConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(EsSyncConsumer.class);

    private final EsProductService esProductService;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public EsSyncConsumer(EsProductService esProductService, RabbitTemplate rabbitTemplate,
                         ObjectMapper objectMapper) {
        this.esProductService = esProductService;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(queues = MqConstant.ES_SYNC_QUEUE)
    public void consume(String message) {
        if (message == null || message.trim().isEmpty()) {
            LOGGER.warn("收到空的 ES 同步消息，忽略");
            return;
        }
        EsSyncMessage syncMsg;
        try {
            syncMsg = objectMapper.readValue(message, EsSyncMessage.class);
        } catch (Exception e) {
            LOGGER.error("ES 同步消息解析失败，忽略", e);
            return;
        }
        if (syncMsg.getProductId() == null || syncMsg.getAction() == null) {
            LOGGER.warn("ES 同步消息字段不完整，忽略 message={}", message);
            return;
        }

        try {
            if ("UPSERT".equalsIgnoreCase(syncMsg.getAction())) {
                esProductService.create(syncMsg.getProductId());
                LOGGER.info("ES UPSERT 成功 productId={}", syncMsg.getProductId());
            } else if ("DELETE".equalsIgnoreCase(syncMsg.getAction())) {
                esProductService.delete(syncMsg.getProductId());
                LOGGER.info("ES DELETE 成功 productId={}", syncMsg.getProductId());
            } else {
                LOGGER.warn("未知 action={}，忽略", syncMsg.getAction());
            }
        } catch (Exception e) {
            LOGGER.error("ES 同步失败 productId={} action={} retryCount={}",
                    syncMsg.getProductId(), syncMsg.getAction(), syncMsg.getRetryCount(), e);
            if (syncMsg.getRetryCount() + 1 >= MqConstant.ES_RETRY_MAX_TIMES) {
                LOGGER.error("ES 同步重试超限，丢弃 productId={} action={}",
                        syncMsg.getProductId(), syncMsg.getAction());
            } else {
                // 发 es.retry，retryCount+1
                syncMsg.setRetryCount(syncMsg.getRetryCount() + 1);
                try {
                    rabbitTemplate.convertAndSend(MqConstant.ES_SYNC_EXCHANGE,
                            MqConstant.ES_RETRY_ROUTING_KEY, objectMapper.writeValueAsString(syncMsg));
                    LOGGER.info("ES 同步重试已投递 productId={} retryCount={}",
                            syncMsg.getProductId(), syncMsg.getRetryCount());
                } catch (Exception ex) {
                    LOGGER.error("ES 重试消息投递失败 productId={}", syncMsg.getProductId(), ex);
                }
            }
        }
    }
}
