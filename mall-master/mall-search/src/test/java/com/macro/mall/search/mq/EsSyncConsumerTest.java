package com.macro.mall.search.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.MqConstant;
import com.macro.mall.search.service.EsProductService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ES 同步消费者测试：UPSERT→create、DELETE→delete、异常→发 es.retry、超次数→不再投。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EsSyncConsumerTest {

    @Mock
    private EsProductService esProductService;
    @Mock
    private RabbitTemplate rabbitTemplate;

    @Test
    void upsertShouldCallCreate() throws Exception {
        ObjectMapper om = new ObjectMapper();
        EsSyncConsumer consumer = new EsSyncConsumer(esProductService, rabbitTemplate, om);
        String json = om.writeValueAsString(new EsSyncMessage(1L, "UPSERT", 0));

        consumer.consume(json);

        verify(esProductService, times(1)).create(1L);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), anyString());
    }

    @Test
    void deleteShouldCallDelete() throws Exception {
        ObjectMapper om = new ObjectMapper();
        EsSyncConsumer consumer = new EsSyncConsumer(esProductService, rabbitTemplate, om);
        String json = om.writeValueAsString(new EsSyncMessage(2L, "DELETE", 0));

        consumer.consume(json);

        verify(esProductService, times(1)).delete(2L);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), anyString());
    }

    @Test
    void exceptionShouldSendRetry() throws Exception {
        ObjectMapper om = new ObjectMapper();
        EsSyncConsumer consumer = new EsSyncConsumer(esProductService, rabbitTemplate, om);
        String json = om.writeValueAsString(new EsSyncMessage(3L, "UPSERT", 0));

        when(esProductService.create(3L)).thenThrow(new RuntimeException("ES down"));

        consumer.consume(json);

        verify(esProductService, times(1)).create(3L);
        verify(rabbitTemplate, times(1)).convertAndSend(
                eq(MqConstant.ES_SYNC_EXCHANGE),
                eq(MqConstant.ES_RETRY_ROUTING_KEY),
                anyString());
    }

    @Test
    void retryExceededShouldNotSendRetry() throws Exception {
        ObjectMapper om = new ObjectMapper();
        EsSyncConsumer consumer = new EsSyncConsumer(esProductService, rabbitTemplate, om);
        // retryCount=2, +1=3 >= ES_RETRY_MAX_TIMES(3) → 丢弃
        String json = om.writeValueAsString(new EsSyncMessage(4L, "UPSERT", 2));

        when(esProductService.create(4L)).thenThrow(new RuntimeException("ES down"));

        consumer.consume(json);

        verify(esProductService, times(1)).create(4L);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), anyString());
    }
}
