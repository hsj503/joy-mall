package com.macro.mall.portal.service;

import com.macro.mall.portal.domain.ReconcileReport;

/**
 * 定时对账服务：Redis 预扣库存 vs MySQL 有效订单数。
 */
public interface ReconcileService {

    /**
     * 执行一次对账，返回报告并写入 Redis 共享 key。
     */
    ReconcileReport reconcile();
}
