package com.macro.mall.portal.job;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.portal.domain.ReconcileReport;
import com.macro.mall.portal.domain.ReconcileResult;
import com.macro.mall.portal.domain.SeckillActivity;
import com.macro.mall.portal.mapper.AiCallLogMapper;
import com.macro.mall.portal.mapper.SeckillActivityMapper;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import com.macro.mall.portal.service.SeckillCacheService;
import com.macro.mall.portal.service.impl.ReconcileServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 对账判定测试：超卖 / 少卖 / 未预热 / 正常 4 类。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReconcileJobTest {

    @Mock
    private SeckillActivityMapper activityMapper;
    @Mock
    private SeckillOrderMapper orderMapper;
    @Mock
    private SeckillCacheService cacheService;
    @Mock
    private RedisService redisService;
    @Mock
    private AiCallLogMapper aiCallLogMapper;

    @Test
    void oversoldShouldBeDetected() {
        SeckillActivity activity = new SeckillActivity();
        activity.setId(1L);
        activity.setStock(10);
        when(activityMapper.listAll()).thenReturn(Collections.singletonList(activity));
        when(orderMapper.countValidOrders(1L)).thenReturn(8);
        when(cacheService.getStock(1L)).thenReturn(1); // redis=1, expected=10-8=2, diff=-1

        ReconcileServiceImpl service = new ReconcileServiceImpl(activityMapper, orderMapper,
                cacheService, redisService, aiCallLogMapper, new ObjectMapper());
        ReconcileReport report = service.reconcile();

        assertEquals(1, report.getAbnormalCount());
        ReconcileResult result = report.getItems().get(0);
        assertEquals("OVERSOLD", result.getType());
        assertEquals(Integer.valueOf(-1), result.getDiff());
    }

    @Test
    void undersoldShouldBeDetected() {
        SeckillActivity activity = new SeckillActivity();
        activity.setId(2L);
        activity.setStock(10);
        when(activityMapper.listAll()).thenReturn(Collections.singletonList(activity));
        when(orderMapper.countValidOrders(2L)).thenReturn(2);
        when(cacheService.getStock(2L)).thenReturn(9); // redis=9, expected=10-2=8, diff=1

        ReconcileServiceImpl service = new ReconcileServiceImpl(activityMapper, orderMapper,
                cacheService, redisService, aiCallLogMapper, new ObjectMapper());
        ReconcileReport report = service.reconcile();

        assertEquals(1, report.getAbnormalCount());
        ReconcileResult result = report.getItems().get(0);
        assertEquals("UNDERSOLD", result.getType());
        assertEquals(Integer.valueOf(1), result.getDiff());
    }

    @Test
    void notWarmedShouldBeDetected() {
        SeckillActivity activity = new SeckillActivity();
        activity.setId(3L);
        activity.setStock(10);
        when(activityMapper.listAll()).thenReturn(Collections.singletonList(activity));
        when(orderMapper.countValidOrders(3L)).thenReturn(0);
        when(cacheService.getStock(3L)).thenReturn(null); // 未预热

        ReconcileServiceImpl service = new ReconcileServiceImpl(activityMapper, orderMapper,
                cacheService, redisService, aiCallLogMapper, new ObjectMapper());
        ReconcileReport report = service.reconcile();

        assertEquals(0, report.getAbnormalCount()); // NOT_WARMED 不算异常
        ReconcileResult result = report.getItems().get(0);
        assertEquals("NOT_WARMED", result.getType());
    }

    @Test
    void normalShouldBeOk() {
        SeckillActivity activity = new SeckillActivity();
        activity.setId(4L);
        activity.setStock(10);
        when(activityMapper.listAll()).thenReturn(Collections.singletonList(activity));
        when(orderMapper.countValidOrders(4L)).thenReturn(3);
        when(cacheService.getStock(4L)).thenReturn(7); // redis=7, expected=10-3=7, diff=0

        ReconcileServiceImpl service = new ReconcileServiceImpl(activityMapper, orderMapper,
                cacheService, redisService, aiCallLogMapper, new ObjectMapper());
        ReconcileReport report = service.reconcile();

        assertEquals(0, report.getAbnormalCount());
        ReconcileResult result = report.getItems().get(0);
        assertEquals("OK", result.getType());
        assertNotNull(report.getCheckedAt());
    }
}
