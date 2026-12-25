package com.macro.mall.ai.mq;

import com.macro.mall.ai.domain.AiCallLog;
import com.macro.mall.ai.service.AiCallLogService;
import com.macro.mall.common.constant.MqConstant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * AI 调用日志消费者：消费 mall.ai.log.exchange 的 ai.log 消息并落库。
 */
@Component
public class AiCallLogConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(AiCallLogConsumer.class);

    private final AiCallLogService aiCallLogService;

    public AiCallLogConsumer(AiCallLogService aiCallLogService) {
        this.aiCallLogService = aiCallLogService;
    }

    /**
     * 落库一条调用日志；落库异常在 Service 内部吞掉，避免消息无限重投。
     *
     * @param log 调用日志
     */
    @RabbitListener(queues = MqConstant.AI_LOG_QUEUE)
    public void consume(AiCallLog log) {
        if (log == null) {
            LOGGER.warn("收到空的AI调用日志消息，忽略");
            return;
        }
        aiCallLogService.save(log);
    }
}
