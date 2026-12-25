package com.macro.mall.portal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.exception.ApiException;
import com.macro.mall.common.redis.LuaScriptLoader;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.portal.domain.SeckillActivity;
import com.macro.mall.portal.domain.SeckillOrder;
import com.macro.mall.portal.domain.SeckillOrderMessage;
import com.macro.mall.portal.mapper.SeckillActivityMapper;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import com.macro.mall.portal.mq.SeckillOrderConsumer;
import com.macro.mall.portal.service.SeckillCacheService;
import com.macro.mall.portal.service.impl.SeckillServiceImpl;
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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * T04 QA 独立边界验证：补充工程师未覆盖的活动不存在/状态下架、
 * 未知 Lua 码、参数为空、queryResult 有订单、消息字段不全等错误路径。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SeckillQaBoundaryTest {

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
    void nullActivityIdShouldThrowS0003() {
        ApiException e = assertThrows(ApiException.class, () -> seckillService.seckill(null, 2L));
        assertEquals(20003L, e.getErrorCode().getCode());
    }

    @Test
    void nullMemberIdShouldThrowS0003() {
        ApiException e = assertThrows(ApiException.class, () -> seckillService.seckill(1L, null));
        assertEquals(20003L, e.getErrorCode().getCode());
    }

    @Test
    void activityNotFoundShouldThrowS0003BeforeLua() {
        when(activityMapper.selectById(99L)).thenReturn(null);
        ApiException e = assertThrows(ApiException.class, () -> seckillService.seckill(99L, 2L));
        assertEquals(20003L, e.getErrorCode().getCode());
        verifyNoInteractions(redisService, publisher);
    }

    @Test
    void offlineActivityShouldThrowS0003() {
        activity.setStatus(3);
        ApiException e = assertThrows(ApiException.class, () -> seckillService.seckill(1L, 2L));
        assertEquals(20003L, e.getErrorCode().getCode());
        verifyNoInteractions(redisService, publisher);
    }

    @Test
    void unknownLuaCodeShouldMapToS0001WithoutCrash() {
        when(redisService.executeLua(anyString(), anyList(), any(), any())).thenReturn(99L);
        ApiException e = assertThrows(ApiException.class, () -> seckillService.seckill(1L, 2L));
        assertEquals(20001L, e.getErrorCode().getCode(), "未知 Lua 码应落入 default 映射为 S0001");
    }

    @Test
    void queryResultWithOrderShouldReturnStatusAndOrderNo() {
        SeckillOrder order = new SeckillOrder();
        order.setStatus(1);
        order.setOrderNo("SK_QA_001");
        when(orderMapper.selectByActivityAndMember(1L, 2L)).thenReturn(order);
        assertEquals(Integer.valueOf(1), seckillService.queryResult(1L, 2L).getStatus());
        assertEquals("SK_QA_001", seckillService.queryResult(1L, 2L).getOrderNo());
    }

    @Test
    void consumerShouldIgnoreMessageMissingOrderNo() throws Exception {
        ObjectMapper om = new ObjectMapper();
        SeckillOrderConsumer consumer = new SeckillOrderConsumer(orderMapper, om, publisher);
        String json = om.writeValueAsString(
                new SeckillOrderMessage(1L, 2L, 1001L, null, new BigDecimal("9.90")));
        assertDoesNotThrow(() -> consumer.consume(json));
        verifyNoInteractions(orderMapper);
    }
}
