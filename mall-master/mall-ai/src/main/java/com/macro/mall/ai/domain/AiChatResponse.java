package com.macro.mall.ai.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能导购出参。
 *
 * <p>degraded/source 按设计文档 §7.3 必带：网关降级或任一路召回降级时
 * degraded=true，前端据此展示降级提示；source 标明结果来源。</p>
 */
@Getter
@Setter
public class AiChatResponse {

    @Schema(title = "会话ID，可用于追问")
    private Long sessionId;

    @Schema(title = "导购话术")
    private String answer = "";

    @Schema(title = "推荐商品卡片列表")
    private List<RecommendItemDTO> items = new ArrayList<>();

    @Schema(title = "帮助中心原文，仅有依据的服务问答返回引用")
    private List<HelpCitation> citations = List.of();

    @Schema(title = "结果来源: both/es/vector/keyword_search/empty_result/help/help_unanswered")
    private String source = "";

    @Schema(title = "是否触发降级")
    private Boolean degraded = false;

    @Schema(title = "生成话术的 Provider: dify/mock/local")
    private String provider = "";

    @Schema(title = "网关原始来源，便于排查降级链路")
    private String gatewaySource = "";

    @Schema(title = "混合检索来源明细")
    private String searchSource = "";

    @Schema(title = "本次检索请求ID，可用于反馈关联")
    private String requestId = "";
}
