package com.macro.mall.ai.service;

import com.macro.mall.ai.domain.AiFeedbackRequest;
import com.macro.mall.ai.domain.AiSearchFeedback;

import java.util.List;

/**
 * 检索反馈服务：把前端「查看/加购/购买」行为写入 ai_search_feedback。
 */
public interface AiFeedbackService {

    /**
     * 校验反馈参数，供 Controller 区分「参数非法」(A0005/10005) 与「写入失败」(A0006/10006)。
     *
     * @param request 反馈入参
     * @return null 表示合法；否则返回具体非法原因
     */
    String validate(AiFeedbackRequest request);

    /**
     * 记录一条合法反馈。仅落库失败（DB/MQ 异常或 insert 0 行）时返回 false，不抛异常。
     * 调用方须先执行 {@link #validate(AiFeedbackRequest)}。
     *
     * @param request 合法反馈入参
     * @return 是否写入成功
     */
    boolean record(AiFeedbackRequest request);

    /**
     * 按 requestId 查询反馈，供 recall@10 评估使用。
     *
     * @param requestId 检索请求ID
     * @return 反馈列表，异常时返回空列表
     */
    List<AiSearchFeedback> listByRequestId(String requestId);
}
