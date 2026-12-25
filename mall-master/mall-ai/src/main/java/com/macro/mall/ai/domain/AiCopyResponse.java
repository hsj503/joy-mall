package com.macro.mall.ai.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * AI 文案生成出参。
 * degraded/source 按设计文档 §7.3 必带，editable 表示结果允许人工编辑且不覆盖原文。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AiCopyResponse {

    @Schema(title = "生成的文案；降级时为空字符串")
    private String text;

    @Schema(title = "提供者: dify/fastgpt/local/mock")
    private String provider;

    @Schema(title = "是否触发降级")
    private Boolean degraded = false;

    @Schema(title = "结果来源: provider/empty_result 等")
    private String source;

    @Schema(title = "结果是否允许人工编辑")
    private Boolean editable = true;
}
