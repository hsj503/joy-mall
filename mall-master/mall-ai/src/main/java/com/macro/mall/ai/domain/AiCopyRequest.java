package com.macro.mall.ai.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/**
 * AI 文案生成入参。
 */
@Getter
@Setter
public class AiCopyRequest {

    @Schema(title = "商品SKU ID")
    @NotNull(message = "skuId不能为空")
    private Long skuId;

    @Schema(title = "文案类型: title/subtitle/detail/script")
    @NotBlank(message = "文案类型不能为空")
    private String type;

    @Schema(title = "补充要求，可为空")
    private String extra;
}
