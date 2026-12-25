package com.macro.mall.ai.domain;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * ai_search_feedback 表实体，用于 recall@10 评估与点击反馈回写。
 */
@Getter
@Setter
public class AiSearchFeedback {

    private Long id;
    private Long memberId;
    private String keyword;
    private String requestId;
    private Long skuId;
    /** view/cart/buy */
    private String action;
    private BigDecimal score;
    private LocalDateTime createdAt;
}
