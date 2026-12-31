package com.macro.mall.ai.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 智能导购入参。
 *
 * <p>sessionId 为空时新建会话；memberId 为空时按匿名访客 0 处理，
 * 便于 mock-mode 下无需登录即可完整演示。topN 为推荐商品数量，默认 3。</p>
 */
@Getter
@Setter
public class AiChatRequest {

    @Schema(title = "会话ID；为空时自动新建会话")
    private Long sessionId;

    @Schema(title = "会员ID；为空时按匿名访客处理")
    private Long memberId;

    /** 由 AiChatController 显式校验并返回 A0004/10004，避免 @Valid 的 404 接管 */
    @Schema(title = "用户问题，例如「2000 元以内拍照手机」")
    private String question;

    @Schema(title = "推荐商品数量，默认3，范围1~20")
    private Integer topN;

    @Schema(title = "从帮助中心提问时限定为帮助文章，找不到依据也不推荐商品")
    private boolean helpOnly;

    /** 仅由导购服务根据本轮检索结果生成，禁止通过 HTTP 读写。 */
    @JsonIgnore
    @Schema(hidden = true)
    private String catalogContext;

    /** 检索没有候选时由网关直接回复，仍然经过网关限流。 */
    @JsonIgnore
    @Schema(hidden = true)
    private boolean noMatches;
}
