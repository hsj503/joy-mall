package com.macro.mall.admin.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 单个活动对账结果（admin 侧，读 Redis 反序列化用）。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ReconcileResult {
    private Long activityId;
    private Long skuId;
    private Integer configuredStock;
    private Integer validOrderCount;
    private Integer expectedStock;
    private Integer redisStock;
    private Integer diff;
    /** OK / OVERSOLD / UNDERSOLD / NOT_WARMED */
    private String type;
}
