package com.macro.mall.portal.domain;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * seckill_activity 新增表实体（不进 mall-mbg）。
 */
@Getter
@Setter
public class SeckillActivity {
    private Long id;
    private Long skuId;
    private BigDecimal seckillPrice;
    private Integer stock;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    /** 0未开始 1进行中 2已结束 3已下架 */
    private Integer status;
    private LocalDateTime createdAt;
}
