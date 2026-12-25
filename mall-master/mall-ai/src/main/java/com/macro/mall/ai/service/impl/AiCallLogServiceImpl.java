package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.domain.AiCallLog;
import com.macro.mall.ai.mapper.AiCallLogMapper;
import com.macro.mall.ai.service.AiCallLogService;
import com.macro.mall.common.constant.MqConstant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/**
 * AI 调用日志服务实现。
 * 正常路径投递 MQ 异步落库；MQ 不可用时同步落库兜底，保证每次调用都有记录。
 */
@Service
public class AiCallLogServiceImpl implements AiCallLogService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AiCallLogServiceImpl.class);

    private final RabbitTemplate rabbitTemplate;
    private final AiCallLogMapper aiCallLogMapper;

    public AiCallLogServiceImpl(RabbitTemplate rabbitTemplate, AiCallLogMapper aiCallLogMapper) {
        this.rabbitTemplate = rabbitTemplate;
        this.aiCallLogMapper = aiCallLogMapper;
    }

    @Override
    public void asyncLog(AiCallLog log) {
        if (log == null) {
            return;
        }
        try {
            rabbitTemplate.convertAndSend(MqConstant.AI_LOG_EXCHANGE, MqConstant.AI_LOG_ROUTING_KEY, log);
        } catch (Exception e) {
            LOGGER.warn("AI调用日志MQ投递失败，降级为同步落库", e);
            save(log);
        }
    }

    @Override
    public void save(AiCallLog log) {
        if (log == null) {
            return;
        }
        try {
            aiCallLogMapper.insert(log);
        } catch (Exception e) {
            // 日志写失败绝不能影响业务调用
            LOGGER.error("AI调用日志落库失败 module={} provider={}", log.getModule(), log.getProvider(), e);
        }
    }
}
