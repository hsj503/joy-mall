package com.macro.mall.ai.domain;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * ai_chat_message 表实体。sku_ids 存推荐 SKU 的 JSON 数组字符串。
 */
@Getter
@Setter
public class AiChatMessage {

    private Long id;
    private Long sessionId;
    /** user/assistant/system */
    private String role;
    private String content;
    private String skuIds;
    private LocalDateTime createdAt;
}
