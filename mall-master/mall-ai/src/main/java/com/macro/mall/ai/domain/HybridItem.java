package com.macro.mall.ai.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * 混合检索单条命中。
 *
 * <p>score 为 RRF 融合分 Σ1/(k+rank_i) 叠加轻量业务加权；
 * source 标明该 SKU 的召回来源：es / vector / both / fallback。</p>
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HybridItem {

    @Schema(title = "商品SKU ID")
    private Long skuId;

    @Schema(title = "RRF 融合得分")
    private Double score;

    @Schema(title = "召回来源: es/vector/both/fallback")
    private String source;

    @Schema(title = "商品名称")
    private String name;

    @Schema(title = "商品副标题")
    private String subTitle;

    @Schema(title = "商品价格")
    private BigDecimal price;

    @Schema(title = "商品图片")
    private String pic;

    @Schema(title = "推荐理由（由召回来源生成）")
    private String reason;

    /** 仅供导购构建模型上下文，标记本轮已从上架商品表核实的命中。 */
    @JsonIgnore
    @Schema(hidden = true)
    private boolean catalogVerified;
}
