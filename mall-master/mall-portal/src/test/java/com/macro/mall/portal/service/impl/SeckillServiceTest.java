package com.macro.mall.portal.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.MqConstant;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.common.redis.LuaScriptLoader;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.portal.domain.SeckillActivity;
import com.macro.mall.portal.mapper.SeckillActivityMapper;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import com.macro.mall.portal.service.SeckillCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import com.macro.mall.portal.mq.SeckillPublisher;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 秒杀核心单元测试：Lua 返回码映射、MQ 投递、失败回滚，全程 mock 不依赖中间件。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SeckillServiceTest {

    @Mock
    private SeckillActivityMapper activityMapper;
    @Mock
    private SeckillOrderMapper orderMapper;
    @Mock
    private RedisService redisService;
    @Mock
    private LuaScriptLoader luaScriptLoader;
    @Mock
    private SeckillPublisher publisher;
    @Mock
    private SeckillCacheService cacheService;

    private SeckillServiceImpl seckillService;
    private SeckillActivity activity;

    @BeforeEach
    void setUp() {
        seckillService = new SeckillServiceImpl(activityMapper, orderMapper, redisService,
                luaScriptLoader, publisher, new ObjectMapper(), cacheService);
        activity = new SeckillActivity();
        activity.setId(1L);
        activity.setSkuId(1001L);
        activity.setSeckillPrice(new BigDecimal("9.90"));
        activity.setStock(10);
        activity.setStartTime(LocalDateTime.now().minusMinutes(5));
        activity.setEndTime(LocalDateTime.now().plusMinutes(5));
        activity.setStatus(1);
        when(activityMapper.selectById(1L)).thenReturn(activity);
        when(luaScriptLoader.getScript(LuaScriptLoader.SECKILL_DEDUCT)).thenReturn("-- seckill script --");
    }

    @Test
    void deductSuccessShouldSendMqMessage() {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(1L);

        Long result = seckillService.seckill(1L, 2L);

        assertEquals(0L, result);
        verify(redisService).executeLua(eq("-- seckill script --"),
                eq(Arrays.asList(RedisKey.seckillStock(1L), RedisKey.seckillUser(1L, 2L))),
                eq("2"), eq(1));
        verify(publisher).publish(eq(MqConstant.SECKILL_EXCHANGE),
                eq(MqConstant.SECKILL_ORDER_ROUTING_KEY), anyString());
    }

    @Test
    void soldOutShouldThrowS0001WithoutMq() {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(0L);

        ApiException exception = assertThrows(ApiException.class, () -> seckillService.seckill(1L, 2L));

        assertEquals(20001L, exception.getErrorCode().getCode());
        verifyNoInteractions(publisher);
    }

    @Test
    void duplicateOrderShouldThrowS0002WithoutMq() {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(-1L);

        ApiException exception = assertThrows(ApiException.class, () -> seckillService.seckill(1L, 2L));

        assertEquals(20002L, exception.getErrorCode().getCode());
        verifyNoInteractions(publisher);
    }

    @Test
    void notWarmedUpShouldThrowS0003WithoutMq() {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(-2L);

        ApiException exception = assertThrows(ApiException.class, () -> seckillService.seckill(1L, 2L));

        assertEquals(20003L, exception.getErrorCode().getCode());
        verifyNoInteractions(publisher);
    }

    @Test
    void invalidArgumentShouldThrowS0003() {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(-3L);

        ApiException exception = assertThrows(ApiException.class, () -> seckillService.seckill(1L, 2L));

        assertEquals(20003L, exception.getErrorCode().getCode());
        verifyNoInteractions(publisher);
    }

    @Test
    void mqFailureShouldThrowS0004AndRollbackStock() {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(1L);
        when(luaScriptLoader.getScript(LuaScriptLoader.SECKILL_CANCEL_RESERVATION)).thenReturn("rollback");
        when(redisService.executeLua(eq("rollback"), anyList(), eq("2"))).thenReturn(1L);
        doThrow(new SeckillPublisher.Undelivered("mq down", null)).when(publisher)
                .publish(anyString(), anyString(), anyString());

        ApiException exception = assertThrows(ApiException.class, () -> seckillService.seckill(1L, 2L));

        assertEquals(20004L, exception.getErrorCode().getCode());
        verify(redisService).executeLua("rollback",
                Arrays.asList(RedisKey.seckillStock(1L), RedisKey.seckillUser(1L, 2L)), "2");
    }

    @Test
    void uncertainDeliveryMustKeepReservation() {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(1L);
        doThrow(new IllegalStateException("timeout")).when(publisher).publish(anyString(), anyString(), anyString());
        ApiException error = assertThrows(ApiException.class, () -> seckillService.seckill(1L, 2L));
        assertEquals(20004L, error.getErrorCode().getCode());
        verify(redisService).executeLua(anyString(), anyList(), any(), any());
        org.mockito.Mockito.verifyNoMoreInteractions(redisService);
    }

    @Test
    void outsideActivityWindowShouldThrowS0003BeforeLua() {
        activity.setEndTime(LocalDateTime.now().minusMinutes(1));

        ApiException exception = assertThrows(ApiException.class, () -> seckillService.seckill(1L, 2L));

        assertEquals(20003L, exception.getErrorCode().getCode());
        verifyNoInteractions(redisService, publisher);
    }

    @Test
    void queryResultBeforeOrderShouldReturnQueuedStatus() {
        when(orderMapper.selectByActivityAndMember(anyLong(), anyLong())).thenReturn(null);

        assertEquals(Integer.valueOf(0), seckillService.queryResult(1L, 2L).getStatus());
    }
}
