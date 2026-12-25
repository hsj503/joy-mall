package com.macro.mall.ai.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * 混合检索结果（含召回来源与降级标记）。
 *
 * <p>requestId 供 ai_search_feedback.request_id 关联，用于 recall@10 评估；
 * esCount/vectorCount 便于对比「纯 ES vs 混合」召回覆盖。</p>
 */
@Getter
@Setter
public class HybridSearchResult {

    @Schema(title = "检索关键词")
    private String keyword = "";

    @Schema(title = "本次检索请求ID")
    private String requestId = "";

    @Schema(title = "RRF 融合后的有序命中列表")
    private List<HybridItem> items = new ArrayList<>();

    @Schema(title = "参与融合的通道: both/es/vector/fallback")
    private String source = "";

    @Schema(title = "任一路召回失败/为空时为 true")
    private Boolean degraded = false;

    @Schema(title = "关键词召回条数")
    private Integer esCount = 0;

    @Schema(title = "向量召回条数")
    private Integer vectorCount = 0;

    @Schema(title = "本次使用的 RRF k 值")
    private Integer rrfK = 60;

    @Schema(title = "说明信息")
    private String message = "";
}
