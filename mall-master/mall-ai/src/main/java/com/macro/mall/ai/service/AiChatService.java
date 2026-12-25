package com.macro.mall.ai.service;

import com.macro.mall.ai.domain.AiChatMessage;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;

import java.util.List;

/**
 * 智能导购服务：会话编排 + 网关话术 + 混合检索推荐 + 消息持久化。
 */
public interface AiChatService {

    /**
     * 智能导购主流程。
     *
     * @param request 导购请求（sessionId 为空时新建会话）
     * @return 含 sessionId/answer/items/source/degraded 的响应
     */
    AiChatResponse chat(AiChatRequest request);

    /**
     * 查询会话历史消息。
     *
     * @param sessionId 会话ID
     * @return 消息列表，异常时返回空列表
     */
    List<AiChatMessage> listMessages(Long sessionId);

    /**
     * 新建会话。
     *
     * @param memberId 会员ID，可为空（按匿名访客处理）
     * @return 会话ID；落库失败时返回 0
     */
    Long createSession(Long memberId);
}
