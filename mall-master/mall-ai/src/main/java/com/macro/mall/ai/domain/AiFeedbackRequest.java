package com.macro.mall.ai.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * 检索反馈写入入参。前端在商品卡「查看/加购/购买」时回写。
 */
@Getter
@Setter
public class AiFeedbackRequest {

    @Schema(title = "会员ID，可为空")
    private Long memberId;

    @Schema(title = "检索关键词")
    private String keyword;

    @Schema(title = "关联 /search/hybrid 返回的 requestId")
    private String requestId;

    /** 由 AiFeedbackServiceImpl.validate 校验并返回 A0005/10005 */
    @Schema(title = "商品SKU ID")
    private Long skuId;

    @Schema(title = "行为: view/cart/buy")
    private String action;

    @Schema(title = "评分，可为空")
    private BigDecimal score;
}
