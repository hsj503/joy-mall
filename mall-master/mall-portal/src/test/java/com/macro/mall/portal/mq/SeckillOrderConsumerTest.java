package com.macro.mall.portal.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.MqConstant;
import com.macro.mall.portal.domain.SeckillOrder;
import com.macro.mall.portal.domain.SeckillOrderMessage;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.macro.mall.portal.mq.SeckillPublisher;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 验证 MQ 重复消息只落库一次：唯一索引 + INSERT IGNORE 返回 0 表示重复。
 * T05: 落库成功(inserted==1)才投延迟关单消息，重复消息(inserted==0)不投。
 */
@ExtendWith(MockitoExtension.class)
class SeckillOrderConsumerTest {

    @Mock
    private SeckillOrderMapper orderMapper;

    @Mock
    private SeckillPublisher publisher;

    @Test
    void duplicateMessageShouldOnlyInsertOnce() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        SeckillOrderConsumer consumer = new SeckillOrderConsumer(orderMapper, objectMapper, publisher);
        SeckillOrderMessage message = new SeckillOrderMessage(
                1L, 2L, 1001L, "SK000000001", new BigDecimal("9.90"));
        String json = objectMapper.writeValueAsString(message);

        when(orderMapper.insertIgnore(any(SeckillOrder.class))).thenReturn(1, 0);

        assertDoesNotThrow(() -> consumer.consume(json));
        assertDoesNotThrow(() -> consumer.consume(json));

        ArgumentCaptor<SeckillOrder> captor = ArgumentCaptor.forClass(SeckillOrder.class);
        verify(orderMapper, times(2)).insertIgnore(captor.capture());
        assertEquals("SK000000001", captor.getAllValues().get(0).getOrderNo());
        assertEquals(Integer.valueOf(1), captor.getAllValues().get(0).getStatus());
        assertEquals("SK000000001", captor.getAllValues().get(1).getOrderNo());
        assertEquals(2L, captor.getAllValues().get(1).getMemberId());

        verify(publisher, times(1)).publish(anyString(), anyString(), anyString());
    }

    @Test
    void invalidMessageShouldBeIgnored() {
        ObjectMapper objectMapper = new ObjectMapper();
        SeckillOrderConsumer consumer = new SeckillOrderConsumer(orderMapper, objectMapper, publisher);

        assertDoesNotThrow(() -> consumer.consume("{bad json"));
        assertDoesNotThrow(() -> consumer.consume(""));

        verify(orderMapper, times(0)).insertIgnore(any(SeckillOrder.class));
        verify(publisher, never()).publish(anyString(), anyString(), anyString());
    }

    @Test
    void insertedOneShouldSendDelayMessage() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        SeckillOrderConsumer consumer = new SeckillOrderConsumer(orderMapper, objectMapper, publisher);
        SeckillOrderMessage message = new SeckillOrderMessage(
                1L, 2L, 1001L, "SK000000002", new BigDecimal("9.90"));
        String json = objectMapper.writeValueAsString(message);

        when(orderMapper.insertIgnore(any(SeckillOrder.class))).thenReturn(1);

        assertDoesNotThrow(() -> consumer.consume(json));

        verify(orderMapper, times(1)).insertIgnore(any(SeckillOrder.class));
        verify(publisher, times(1)).publish(
                org.mockito.ArgumentMatchers.eq(MqConstant.ORDER_DELAY_EXCHANGE),
                org.mockito.ArgumentMatchers.eq(MqConstant.ORDER_DELAY_ROUTING_KEY),
                anyString());
    }

    @Test
    void insertedZeroShouldNotSendDelayMessage() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        SeckillOrderConsumer consumer = new SeckillOrderConsumer(orderMapper, objectMapper, publisher);
        SeckillOrderMessage message = new SeckillOrderMessage(
                1L, 2L, 1001L, "SK000000003", new BigDecimal("9.90"));
        String json = objectMapper.writeValueAsString(message);

        when(orderMapper.insertIgnore(any(SeckillOrder.class))).thenReturn(0);

        assertDoesNotThrow(() -> consumer.consume(json));

        verify(publisher, never()).publish(anyString(), anyString(), anyString());
    }
}
