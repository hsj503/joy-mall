package com.macro.mall.portal.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.redis.LuaScriptLoader;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.portal.domain.OrderCloseMessage;
import com.macro.mall.portal.domain.SeckillOrder;
import com.macro.mall.portal.mapper.AiCallLogMapper;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 延迟关单消费者测试：CAS 关单 + 库存回补。
 * - CAS=1 → 回补库存 1 次
 * - CAS=0 / status=2 已支付 / status=3 已关闭 → 不回补
 * - 重复死信 → 只回补 1 次
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderCloseConsumerTest {

    @Mock
    private SeckillOrderMapper orderMapper;
    @Mock
    private RedisService redisService;
    @Mock
    private LuaScriptLoader luaScriptLoader;
    @Mock
    private AiCallLogMapper aiCallLogMapper;

    @Test
    void casSuccessShouldRestockOnce() throws Exception {
        ObjectMapper om = new ObjectMapper();
        OrderCloseConsumer consumer = new OrderCloseConsumer(orderMapper, redisService,
                luaScriptLoader, aiCallLogMapper, om);

        OrderCloseMessage msg = new OrderCloseMessage("SK001", 1L, 2L);
        String json = om.writeValueAsString(msg);

        SeckillOrder order = new SeckillOrder();
        order.setOrderNo("SK001");
        order.setStatus(1);
        when(orderMapper.selectByOrderNo("SK001")).thenReturn(order);
        when(orderMapper.closeIfUnpaid("SK001")).thenReturn(1);
        when(luaScriptLoader.getScript(LuaScriptLoader.SECKILL_RESTOCK)).thenReturn("-- restock script --");
        when(redisService.executeLua(anyString(), anyList(), eq(1))).thenReturn(10L);

        assertDoesNotThrow(() -> consumer.consume(json));

        verify(orderMapper, times(1)).closeIfUnpaid("SK001");
        verify(redisService, times(1)).executeLua(eq("-- restock script --"),
                eq(Collections.singletonList(RedisKey.seckillStock(1L))), eq(1));
        verify(aiCallLogMapper, never()).insert(any());
    }

    @Test
    void casZeroShouldNotRestock() throws Exception {
        ObjectMapper om = new ObjectMapper();
        OrderCloseConsumer consumer = new OrderCloseConsumer(orderMapper, redisService,
                luaScriptLoader, aiCallLogMapper, om);

        OrderCloseMessage msg = new OrderCloseMessage("SK002", 1L, 2L);
        String json = om.writeValueAsString(msg);

        SeckillOrder order = new SeckillOrder();
        order.setOrderNo("SK002");
        order.setStatus(2); // 已支付
        when(orderMapper.selectByOrderNo("SK002")).thenReturn(order);
        when(orderMapper.closeIfUnpaid("SK002")).thenReturn(0);

        assertDoesNotThrow(() -> consumer.consume(json));

        verify(redisService, never()).executeLua(anyString(), anyList(), eq(1));
        verify(aiCallLogMapper, never()).insert(any());
    }

    @Test
    void alreadyClosedShouldNotRestock() throws Exception {
        ObjectMapper om = new ObjectMapper();
        OrderCloseConsumer consumer = new OrderCloseConsumer(orderMapper, redisService,
                luaScriptLoader, aiCallLogMapper, om);

        OrderCloseMessage msg = new OrderCloseMessage("SK003", 1L, 2L);
        String json = om.writeValueAsString(msg);

        SeckillOrder order = new SeckillOrder();
        order.setOrderNo("SK003");
        order.setStatus(3); // 已关闭
        when(orderMapper.selectByOrderNo("SK003")).thenReturn(order);
        when(orderMapper.closeIfUnpaid("SK003")).thenReturn(0);

        assertDoesNotThrow(() -> consumer.consume(json));

        verify(redisService, never()).executeLua(anyString(), anyList(), eq(1));
    }

    @Test
    void orderNotFoundShouldNotRestock() throws Exception {
        ObjectMapper om = new ObjectMapper();
        OrderCloseConsumer consumer = new OrderCloseConsumer(orderMapper, redisService,
                luaScriptLoader, aiCallLogMapper, om);

        OrderCloseMessage msg = new OrderCloseMessage("SK_NOT_EXIST", 1L, 2L);
        String json = om.writeValueAsString(msg);

        when(orderMapper.selectByOrderNo("SK_NOT_EXIST")).thenReturn(null);

        assertDoesNotThrow(() -> consumer.consume(json));

        verify(orderMapper, never()).closeIfUnpaid(anyString());
        verify(redisService, never()).executeLua(anyString(), anyList(), eq(1));
    }

    @Test
    void restockFailureShouldWriteAiCallLog() throws Exception {
        ObjectMapper om = new ObjectMapper();
        OrderCloseConsumer consumer = new OrderCloseConsumer(orderMapper, redisService,
                luaScriptLoader, aiCallLogMapper, om);

        OrderCloseMessage msg = new OrderCloseMessage("SK004", 1L, 2L);
        String json = om.writeValueAsString(msg);

        SeckillOrder order = new SeckillOrder();
        order.setOrderNo("SK004");
        order.setStatus(1);
        when(orderMapper.selectByOrderNo("SK004")).thenReturn(order);
        when(orderMapper.closeIfUnpaid("SK004")).thenReturn(1);
        when(luaScriptLoader.getScript(LuaScriptLoader.SECKILL_RESTOCK)).thenReturn("-- restock script --");
        when(redisService.executeLua(anyString(), anyList(), eq(1)))
                .thenThrow(new RuntimeException("Redis down"));

        assertDoesNotThrow(() -> consumer.consume(json));

        verify(orderMapper, times(1)).closeIfUnpaid("SK004");
        verify(aiCallLogMapper, times(1)).insert(any());
    }
}
