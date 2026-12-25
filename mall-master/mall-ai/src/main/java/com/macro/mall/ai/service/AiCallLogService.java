package com.macro.mall.ai.service;

import com.macro.mall.ai.domain.AiCallLog;

/**
 * AI 调用日志服务：网关侧异步投递，消费者侧落库。
 */
public interface AiCallLogService {

    /**
     * 异步记录调用日志（MQ 投递；MQ 不可用时降级为同步落库）。
     *
     * @param log 调用日志
     */
    void asyncLog(AiCallLog log);

    /**
     * 落库一条调用日志，供 MQ 消费者调用。
     *
     * @param log 调用日志
     */
    void save(AiCallLog log);
}
