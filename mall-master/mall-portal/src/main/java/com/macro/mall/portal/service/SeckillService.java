package com.macro.mall.portal.service;

import com.macro.mall.portal.domain.SeckillActivity;
import com.macro.mall.portal.domain.SeckillResult;

import java.util.List;

/**
 * 秒杀核心服务：活动校验 → 幂等 → Lua 原子预扣 → MQ 削峰 → 异步落库。
 */
public interface SeckillService {

    /**
     * 秒杀下单，预扣成功后立即返回排队中。
     *
     * @param activityId 活动ID
     * @param memberId   会员ID（JWT 解析）
     * @return 0L 表示排队中，订单号由 MQ 异步生成并落库
     */
    Long seckill(Long activityId, Long memberId);

    /**
     * 轮询下单结果。
     *
     * @param activityId 活动ID
     * @param memberId   会员ID
     * @return 结果与订单号
     */
    SeckillResult queryResult(Long activityId, Long memberId);

    /**
     * 可参与活动列表。
     */
    List<SeckillActivity> listActivities();
}
