package com.macro.mall.ai.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * 内部召回候选（关键词通道 / 向量通道 / DB 兜底统一结构）。
 *
 * <p>不属于对外 API，仅用于 RRF 融合前的数据归一化；不进入 mall-mbg。</p>
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecallItem {

    private Long skuId;
    private String name;
    private BigDecimal price;
    private String pic;
    private Integer sale;
    private Integer stock;
    private String subTitle;
    private String categoryName;
    private String brandName;
    /** 只用于商品回查时验证规格，不进入接口返回或模型上下文。 */
    private String skuSpecs;
    /** 仅用于回查后的相关性筛选，不作为跨通道融合得分。 */
    private Double vectorScore;
}
