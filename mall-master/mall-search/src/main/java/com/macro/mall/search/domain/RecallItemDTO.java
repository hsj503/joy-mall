package com.macro.mall.search.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * 内部关键词召回精简结果（供 mall-ai 混合检索使用）。
 *
 * <p>只返回导购所需的轻量字段，避免把 EsProduct 的嵌套属性整体序列化
 * 到 AI 侧；skuId 取 pms_product.id，与商城商品详情路由参数一致。</p>
 */
@Getter
@Setter
public class RecallItemDTO {

    @Schema(title = "商品ID（SKU ID）")
    private Long skuId;

    @Schema(title = "商品名称")
    private String name;

    @Schema(title = "副标题")
    private String subTitle;

    @Schema(title = "价格")
    private BigDecimal price;

    @Schema(title = "销量")
    private Integer sale;

    @Schema(title = "库存")
    private Integer stock;

    @Schema(title = "图片")
    private String pic;
}
