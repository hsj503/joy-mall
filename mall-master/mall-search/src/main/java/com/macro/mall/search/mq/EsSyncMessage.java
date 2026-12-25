package com.macro.mall.search.mq;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * ES 同步 MQ 消息体。
 * action: UPSERT（创建/更新）或 DELETE（删除）。
 * retryCount: 已重试次数。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class EsSyncMessage {
    private Long productId;
    private String action;
    private int retryCount;
}
