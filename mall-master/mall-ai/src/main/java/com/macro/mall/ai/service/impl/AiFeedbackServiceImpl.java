package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.domain.AiFeedbackRequest;
import com.macro.mall.ai.domain.AiSearchFeedback;
import com.macro.mall.ai.mapper.AiSearchFeedbackMapper;
import com.macro.mall.ai.service.AiFeedbackService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 检索反馈写入实现。
 *
 * <p>{@link #validate} 集中校验参数（缺字段/非法 action/score 越界 → A0005），
 * {@link #record} 只负责落库，返回 false 仅代表写入异常（→ A0006）；
 * 两者分离让双轨错误码在生产链路上可达，落库异常绝不抛到 C 端。</p>
 */
@Service
public class AiFeedbackServiceImpl implements AiFeedbackService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AiFeedbackServiceImpl.class);
    private static final Set<String> ALLOWED_ACTIONS =
            new HashSet<>(Arrays.asList("view", "cart", "buy"));
    private static final int MAX_KEYWORD_LENGTH = 128;
    private static final int MAX_REQUEST_ID_LENGTH = 64;

    private final AiSearchFeedbackMapper aiSearchFeedbackMapper;

    public AiFeedbackServiceImpl(AiSearchFeedbackMapper aiSearchFeedbackMapper) {
        this.aiSearchFeedbackMapper = aiSearchFeedbackMapper;
    }

    @Override
    public String validate(AiFeedbackRequest request) {
        if (request == null) {
            return "请求体不能为空";
        }
        if (request.getSkuId() == null) {
            return "skuId不能为空";
        }
        if (request.getAction() == null || request.getAction().trim().isEmpty()) {
            return "action不能为空";
        }
        if (!ALLOWED_ACTIONS.contains(request.getAction().trim().toLowerCase())) {
            return "action必须为 view/cart/buy";
        }
        BigDecimal score = request.getScore();
        if (score != null && (score.compareTo(BigDecimal.ZERO) < 0
                || score.compareTo(BigDecimal.ONE) > 0)) {
            return "score必须在0~1之间";
        }
        return null;
    }

    @Override
    public boolean record(AiFeedbackRequest request) {
        // 参数合法性由 Controller 调 validate 保证；此处只负责落库，
        // 因此返回 false 一定代表真正的写入异常，对应 A0006/10006。
        String action = request.getAction().trim().toLowerCase();
        AiSearchFeedback feedback = new AiSearchFeedback();
        feedback.setMemberId(request.getMemberId() == null ? 0L : request.getMemberId());
        feedback.setKeyword(truncate(request.getKeyword(), MAX_KEYWORD_LENGTH));
        feedback.setRequestId(truncate(request.getRequestId(), MAX_REQUEST_ID_LENGTH));
        feedback.setSkuId(request.getSkuId());
        feedback.setAction(action);
        feedback.setScore(request.getScore());
        try {
            return aiSearchFeedbackMapper.insert(feedback) > 0;
        } catch (Exception e) {
            LOGGER.warn("检索反馈落库失败 skuId={} action={}", request.getSkuId(), action, e);
            return false;
        }
    }

    @Override
    public List<AiSearchFeedback> listByRequestId(String requestId) {
        if (requestId == null || requestId.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            List<AiSearchFeedback> list = aiSearchFeedbackMapper.listByRequestId(requestId.trim());
            return list == null ? Collections.emptyList() : list;
        } catch (Exception e) {
            LOGGER.warn("查询检索反馈失败 requestId={}", requestId, e);
            return Collections.emptyList();
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
