package com.macro.mall.portal.domain;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * seckill_order 新增表实体（不进 mall-mbg）。
 */
@Getter
@Setter
public class SeckillOrder {
    private Long id;
    private Long activityId;
    private Long memberId;
    private Long skuId;
    private String orderNo;
    private BigDecimal seckillPrice;
    /** 0排队中 1待支付 2已支付 3已关闭 4失败 */
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime paidAt;
}
