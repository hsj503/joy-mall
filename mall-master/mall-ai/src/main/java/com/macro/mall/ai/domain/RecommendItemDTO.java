package com.macro.mall.ai.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * 导购会话中的推荐商品卡片。
 *
 * <p>设计文档 §3.2 仅要求 skuId/reason/score；额外携带展示字段
 * name/price/pic/source，供前端直接渲染可点击商品卡，无需二次查库。</p>
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecommendItemDTO {

    @Schema(title = "商品SKU ID（mall 中等于 pms_product.id）")
    private Long skuId;

    @Schema(title = "推荐理由")
    private String reason;

    @Schema(title = "RRF 融合得分")
    private Double score;

    @Schema(title = "商品名称")
    private String name;

    @Schema(title = "商品价格")
    private BigDecimal price;

    @Schema(title = "商品图片")
    private String pic;

    @Schema(title = "召回来源: es/vector/both/fallback")
    private String source;
}
