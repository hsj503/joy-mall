package com.macro.mall.portal.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.service.RedisService;
import com.macro.mall.portal.domain.ReconcileReport;
import com.macro.mall.portal.domain.ReconcileResult;
import com.macro.mall.portal.domain.SeckillActivity;
import com.macro.mall.portal.mapper.AiCallLogMapper;
import com.macro.mall.portal.mapper.SeckillActivityMapper;
import com.macro.mall.portal.mapper.SeckillOrderMapper;
import com.macro.mall.portal.service.ReconcileService;
import com.macro.mall.portal.service.SeckillCacheService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 对账实现：configuredStock = seckill_activity.stock；
 * validOrderCount = COUNT(*) WHERE status IN (1,2)（排除已关闭3/失败4）；
 * expectedStock = configuredStock - validOrderCount；
 * diff = redisStock - expectedStock；diff==0 OK / diff<0 OVERSOLD / diff>0 UNDERSOLD / null NOT_WARMED。
 */
@Service
public class ReconcileServiceImpl implements ReconcileService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReconcileServiceImpl.class);

    private final SeckillActivityMapper activityMapper;
    private final SeckillOrderMapper orderMapper;
    private final SeckillCacheService cacheService;
    private final RedisService redisService;
    private final AiCallLogMapper aiCallLogMapper;
    private final ObjectMapper objectMapper;

    @Value("${mall.reconcile.result-ttl-seconds:3600}")
    private long resultTtlSeconds;

    public ReconcileServiceImpl(SeckillActivityMapper activityMapper, SeckillOrderMapper orderMapper,
                                SeckillCacheService cacheService, RedisService redisService,
                                AiCallLogMapper aiCallLogMapper, ObjectMapper objectMapper) {
        this.activityMapper = activityMapper;
        this.orderMapper = orderMapper;
        this.cacheService = cacheService;
        this.redisService = redisService;
        this.aiCallLogMapper = aiCallLogMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public ReconcileReport reconcile() {
        List<SeckillActivity> activities = activityMapper.listAll();
        List<ReconcileResult> items = new ArrayList<>();
        int abnormalCount = 0;

        for (SeckillActivity activity : activities) {
            ReconcileResult result = reconcileOne(activity);
            items.add(result);
            if (!"OK".equals(result.getType()) && !"NOT_WARMED".equals(result.getType())) {
                abnormalCount++;
            }
        }

        ReconcileReport report = new ReconcileReport(
                LocalDateTime.now(), activities.size(), abnormalCount, items);

        // 写入 Redis 共享 key（admin 读）
        try {
            String json = objectMapper.writeValueAsString(report);
            redisService.set(RedisKey.RECONCILE_LAST_KEY, json, resultTtlSeconds);
        } catch (Exception e) {
            LOGGER.error("对账结果写入 Redis 失败", e);
        }

        // abnormalCount>0 才写 1 条 warn 级汇总日志 + ai_call_log
        if (abnormalCount > 0) {
            LOGGER.warn("对账发现异常 abnormalCount={} totalActivities={}", abnormalCount, activities.size());
            try {
                com.macro.mall.portal.domain.AiCallLog log = com.macro.mall.portal.domain.AiCallLog.builder()
                        .module("reconcile")
                        .provider("local")
                        .apiPath("/admin/seckill/reconcile")
                        .success(false)
                        .fallback(true)
                        .errorMsg("对账异常 count=" + abnormalCount)
                        .build();
                aiCallLogMapper.insert(log);
            } catch (Exception ex) {
                LOGGER.error("写入对账 ai_call_log 失败", ex);
            }
        }

        return report;
    }

    private ReconcileResult reconcileOne(SeckillActivity activity) {
        int configuredStock = activity.getStock() == null ? 0 : activity.getStock();
        int validOrderCount = orderMapper.countValidOrders(activity.getId());
        int expectedStock = configuredStock - validOrderCount;
        Integer redisStock = cacheService.getStock(activity.getId());

        ReconcileResult result = new ReconcileResult();
        result.setActivityId(activity.getId());
        result.setSkuId(activity.getSkuId());
        result.setConfiguredStock(configuredStock);
        result.setValidOrderCount(validOrderCount);
        result.setExpectedStock(expectedStock);

        if (redisStock == null) {
            result.setRedisStock(null);
            result.setDiff(null);
            result.setType("NOT_WARMED");
            return result;
        }

        result.setRedisStock(redisStock);
        int diff = redisStock - expectedStock;
        result.setDiff(diff);
        if (diff == 0) {
            result.setType("OK");
        } else if (diff < 0) {
            result.setType("OVERSOLD");
        } else {
            result.setType("UNDERSOLD");
        }
        return result;
    }
}
