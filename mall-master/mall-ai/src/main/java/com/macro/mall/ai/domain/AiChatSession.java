package com.macro.mall.ai.domain;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * ai_chat_session 表实体。created_at/updated_at 由数据库维护。
 */
@Getter
@Setter
public class AiChatSession {

    private Long id;
    private Long memberId;
    private String title;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
