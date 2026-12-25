package com.macro.mall.portal.job;

import com.macro.mall.portal.service.ReconcileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时对账 Job：Redis 预扣库存 vs MySQL 有效订单数。
 * portal 已有 SpringTaskConfig 的 @EnableScheduling。
 * 只记录不自动修数据。
 */
@Component
public class ReconcileJob {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReconcileJob.class);

    private final ReconcileService reconcileService;

    @Value("${mall.reconcile.enabled:true}")
    private boolean enabled;

    public ReconcileJob(ReconcileService reconcileService) {
        this.reconcileService = reconcileService;
    }

    @Scheduled(cron = "${mall.reconcile.cron:0 0/5 * * * ?}")
    public void run() {
        if (!enabled) {
            return;
        }
        LOGGER.info("定时对账开始");
        try {
            reconcileService.reconcile();
        } catch (Exception e) {
            LOGGER.error("定时对账执行失败", e);
        }
    }
}
