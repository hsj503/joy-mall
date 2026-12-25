package com.macro.mall.ai.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * POST /search/hybrid 的 JSON 入参（GET 使用同名查询参数）。
 */
@Getter
@Setter
public class HybridSearchRequest {

    /** 由 AiSearchController 显式校验，GET/POST 返回同一错误 */
    @Schema(title = "检索关键词")
    private String keyword;

    @Schema(title = "返回条数，默认20")
    private Integer topN;

    @Schema(title = "RRF 参数 k，默认60")
    private Integer rrfK;
}
