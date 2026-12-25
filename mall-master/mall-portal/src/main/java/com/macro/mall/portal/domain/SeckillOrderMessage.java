package com.macro.mall.portal.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * 秒杀下单 MQ 消息体：Redis 预扣成功后投递，Consumer 异步落库。
 * 消息体发送时序列化为 JSON 字符串，避免改动工程既有 MQ 转换器。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SeckillOrderMessage {
    private Long activityId;
    private Long memberId;
    private Long skuId;
    private String orderNo;
    private BigDecimal seckillPrice;
}
