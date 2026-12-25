package com.macro.mall.portal.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 单个活动的对账结果。
 * type: OK / OVERSOLD / UNDERSOLD / NOT_WARMED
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
