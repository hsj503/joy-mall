package com.macro.mall.admin.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.MqConstant;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/**
 * ES 同步消息生产者：手动触发商品上下架同步到 ES。
 */
@Service
public class EsSyncProducer {

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public EsSyncProducer(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * 发送 ES 同步消息。
     *
     * @param productId 商品 ID
     * @param action    UPSERT 或 DELETE
     */
    public void sendSync(Long productId, String action) {
        try {
            String json = objectMapper.writeValueAsString(
                    new EsSyncMessagePayload(productId, action, 0));
            rabbitTemplate.convertAndSend(MqConstant.ES_SYNC_EXCHANGE,
                    MqConstant.ES_SYNC_ROUTING_KEY, json);
        } catch (Exception e) {
            throw new RuntimeException("ES 同步消息投递失败 productId=" + productId, e);
        }
    }

    /** 内部消息体，避免依赖 mall-search 的类 */
    private static class EsSyncMessagePayload {
        private final Long productId;
        private final String action;
        private final int retryCount;

        EsSyncMessagePayload(Long productId, String action, int retryCount) {
            this.productId = productId;
            this.action = action;
            this.retryCount = retryCount;
        }

        public Long getProductId() { return productId; }
        public String getAction() { return action; }
        public int getRetryCount() { return retryCount; }
    }
}
