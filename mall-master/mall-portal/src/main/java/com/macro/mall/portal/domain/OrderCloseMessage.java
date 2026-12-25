package com.macro.mall.portal.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 延迟关单 MQ 消息体：按 orderNo 关单，不依赖 orderId。
 * 消息体发送时序列化为 JSON 字符串，避免改动工程既有 MQ 转换器。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class OrderCloseMessage {
    private String orderNo;
    private Long activityId;
    private Long memberId;
}
