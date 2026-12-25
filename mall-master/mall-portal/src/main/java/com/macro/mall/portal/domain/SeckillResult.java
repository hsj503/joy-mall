package com.macro.mall.portal.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 秒杀下单结果轮询响应：status 沿用 seckill_order.status，排队中为 0。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SeckillResult {
    private Integer status;
    private String orderNo;
}
