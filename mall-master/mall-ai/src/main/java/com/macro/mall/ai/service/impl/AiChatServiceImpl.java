package com.macro.mall.ai.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.domain.AiChatMessage;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.domain.AiChatSession;
import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.domain.RecommendItemDTO;
import com.macro.mall.ai.enums.FallbackEnum;
import com.macro.mall.ai.enums.ProviderEnum;
import com.macro.mall.ai.gateway.AiGateway;
import com.macro.mall.ai.mapper.AiChatMessageMapper;
import com.macro.mall.ai.mapper.AiChatSessionMapper;
import com.macro.mall.ai.service.AiChatService;
import com.macro.mall.ai.service.HybridSearchService;
import com.macro.mall.common.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 智能导购编排实现。
 *
 * <p>链路：会话创建/续接 → 历史上下文构造检索词 → AiGateway 生成话术
 * （8s 超时/降级/日志）→ HybridSearchService 产出推荐商品 →
 * 用户与助手消息落库 → 透传 degraded/source。</p>
 *
 * <p>所有外部依赖均做异常隔离：MySQL 不可用、网关异常、检索异常都不会
 * 中断演示，响应始终带降级标记（§7.3「核心链路不可被增强能力拖垮」）。</p>
 */
@Service
public class AiChatServiceImpl implements AiChatService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AiChatServiceImpl.class);
    private static final int DEFAULT_TOP_N = 3;
    private static final int MAX_TOP_N = 20;
    private static final int DEFAULT_RRF_K = 60;
    private static final int MAX_TITLE_LENGTH = 120;
    private static final long FALLBACK_SESSION_ID = 0L;
    private static final long ANONYMOUS_MEMBER_ID = 0L;
    private static final String ROLE_USER = "user";
    private static final String ROLE_ASSISTANT = "assistant";

    private final AiGateway aiGateway;
    private final HybridSearchService hybridSearchService;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AiChatServiceImpl(AiGateway aiGateway,
                             HybridSearchService hybridSearchService,
                             AiChatSessionMapper aiChatSessionMapper,
                             AiChatMessageMapper aiChatMessageMapper) {
        this.aiGateway = aiGateway;
        this.hybridSearchService = hybridSearchService;
        this.aiChatSessionMapper = aiChatSessionMapper;
        this.aiChatMessageMapper = aiChatMessageMapper;
    }

    @Override
    public AiChatResponse chat(AiChatRequest request) {
        AiChatResponse response = new AiChatResponse();
        // 参数校验统一在 AiChatController 完成（返回 A0004/10004），
        // 此处不再保留被 @Valid 拦截成死代码的空参分支。
        String question = request.getQuestion().trim();
        int topN = normalizeTopN(request.getTopN());
        Long memberId = request.getMemberId() == null ? ANONYMOUS_MEMBER_ID : request.getMemberId();

        Long sessionId = resolveSession(request.getSessionId(), memberId, question);
        List<AiChatMessage> history = listMessages(sessionId);
        String effectiveQuery = buildEffectiveQuery(question, history);
        saveMessage(sessionId, ROLE_USER, question, null);

        AiChatResponse gatewayResponse = callGateway(request);
        HybridSearchResult hybrid = callHybridSearch(effectiveQuery, topN);
        List<RecommendItemDTO> items = toRecommendItems(hybrid.getItems(), topN);

        boolean degraded = Boolean.TRUE.equals(gatewayResponse.getDegraded())
                || Boolean.TRUE.equals(hybrid.getDegraded());
        // §7.3 降级链：Dify 异常 → 关键词搜索(/esProduct/recall, keyword_search)
        // → 空结果兜底(empty_result)。degraded=true 时统一透传预留枚举值，
        // 通道级细节保留在 gatewaySource / searchSource 供前端与压测识别。
        String source = !degraded ? hybrid.getSource()
                : (items.isEmpty() ? FallbackEnum.EMPTY_RESULT.getCode()
                        : FallbackEnum.KEYWORD_SEARCH.getCode());
        String answer = composeAnswer(gatewayResponse, items, degraded);
        saveMessage(sessionId, ROLE_ASSISTANT, answer, toSkuIdsJson(items));

        response.setSessionId(sessionId);
        response.setAnswer(answer);
        response.setItems(items);
        response.setSource(source);
        response.setDegraded(degraded);
        response.setProvider(gatewayResponse.getProvider());
        response.setGatewaySource(gatewayResponse.getGatewaySource());
        response.setSearchSource(hybrid.getSource());
        response.setRequestId(hybrid.getRequestId());
        return response;
    }

    @Override
    public List<AiChatMessage> listMessages(Long sessionId) {
        if (sessionId == null) {
            return Collections.emptyList();
        }
        try {
            List<AiChatMessage> messages = aiChatMessageMapper.listBySessionId(sessionId);
            return messages == null ? Collections.emptyList() : messages;
        } catch (Exception e) {
            LOGGER.warn("查询会话历史失败，按空上下文继续 sessionId={}", sessionId, e);
            return Collections.emptyList();
        }
    }

    @Override
    public Long createSession(Long memberId) {
        return insertSession(memberId == null ? ANONYMOUS_MEMBER_ID : memberId, "新会话");
    }

    /**
     * 网关异常隔离：AI/Provider 异常转换为 degraded 响应，绝不外抛。
     * 但 ApiException 属于业务异常（典型：T01 @RateLimit 触发的 A0003/10003），
     * 必须原样上抛给 GlobalExceptionHandler，否则会被异常隔离吞掉，
     * 表现为「限流切面生效了前端却永远看不到限流码」。
     */
    private AiChatResponse callGateway(AiChatRequest request) {
        try {
            AiChatResponse gatewayResponse = aiGateway.chat(request);
            if (gatewayResponse != null) {
                return gatewayResponse;
            }
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.warn("AiGateway 调用异常，构造本地降级响应", e);
        }
        AiChatResponse fallback = new AiChatResponse();
        fallback.setAnswer("AI 导购服务暂时不可用，已为您切换为关键词 + 语义混合检索结果。");
        fallback.setDegraded(true);
        fallback.setSource(FallbackEnum.KEYWORD_SEARCH.getCode());
        fallback.setProvider(ProviderEnum.LOCAL.getCode());
        fallback.setGatewaySource(FallbackEnum.KEYWORD_SEARCH.getCode());
        fallback.setItems(new ArrayList<>());
        return fallback;
    }

    /**
     * 混合检索异常隔离 + 降级链：异常或 null 时先用关键词召回兜底（keyword_search），
     * 召回也失败才回落 empty_result，绝不把异常抛到导购链路。
     */
    private HybridSearchResult callHybridSearch(String keyword, int topN) {
        HybridSearchResult result = null;
        try {
            result = hybridSearchService.search(keyword, topN, DEFAULT_RRF_K);
        } catch (Exception e) {
            LOGGER.warn("混合检索异常，尝试关键词召回降级 keyword={}", keyword, e);
        }
        if (result != null && result.getItems() != null && !result.getItems().isEmpty()) {
            return result;
        }
        // 混合检索返回空结果（empty_result / 异常 / null）时进入降级链第 1 级：
        // 再显式走一次关键词召回兜底池，因此 keywordRecallFallback 在运行时可达。
        HybridSearchResult keywordFallback = keywordRecallFallback(topN);
        if (keywordFallback != null) {
            return keywordFallback;
        }
        HybridSearchResult empty = result == null ? new HybridSearchResult() : result;
        empty.setKeyword(keyword);
        empty.setDegraded(true);
        empty.setSource(FallbackEnum.EMPTY_RESULT.getCode());
        if (empty.getItems() == null) {
            empty.setItems(new ArrayList<>());
        }
        empty.setMessage("关键词召回降级也失败，回落空结果兜底");
        return empty;
    }

    /**
     * 降级链第 1 级：用空关键词触发 HybridSearchService 内的 KeywordRecallClient，
     * 非 mock-mode 下实际调用 mall-search 的 /esProduct/recall。
     *
     * @param topN 推荐条数
     * @return 带 keyword_search 标记的降级结果；召回为空或异常时返回 null
     */
    private HybridSearchResult keywordRecallFallback(int topN) {
        try {
            HybridSearchResult result = hybridSearchService.search("", topN, DEFAULT_RRF_K);
            if (result != null && result.getItems() != null && !result.getItems().isEmpty()) {
                result.setDegraded(true);
                result.setSource(FallbackEnum.KEYWORD_SEARCH.getCode());
                result.setMessage("混合检索异常，降级为关键词召回 /esProduct/recall");
                return result;
            }
        } catch (Exception e) {
            LOGGER.warn("关键词召回降级失败，回落空结果兜底", e);
        }
        return null;
    }

    /** 会话续接：sessionId 有效则复用，否则新建；落库失败返回占位 ID 保证演示 */
    private Long resolveSession(Long sessionId, Long memberId, String question) {
        if (sessionId != null) {
            try {
                AiChatSession existing = aiChatSessionMapper.selectById(sessionId);
                if (existing != null) {
                    return sessionId;
                }
            } catch (Exception e) {
                LOGGER.warn("查询会话失败，直接复用传入的 sessionId={}", sessionId, e);
                return sessionId;
            }
        }
        Long created = insertSession(memberId, truncate(question, MAX_TITLE_LENGTH));
        return created != null ? created : (sessionId != null ? sessionId : FALLBACK_SESSION_ID);
    }

    private Long insertSession(Long memberId, String title) {
        AiChatSession session = new AiChatSession();
        session.setMemberId(memberId);
        session.setTitle(title);
        try {
            aiChatSessionMapper.insert(session);
            return session.getId();
        } catch (Exception e) {
            LOGGER.warn("会话落库失败，使用占位会话ID继续演示", e);
            return null;
        }
    }

    /** 消息落库失败不影响导购响应 */
    private void saveMessage(Long sessionId, String role, String content, String skuIds) {
        AiChatMessage message = new AiChatMessage();
        message.setSessionId(sessionId);
        message.setRole(role);
        message.setContent(content);
        message.setSkuIds(skuIds);
        try {
            aiChatMessageMapper.insert(message);
        } catch (Exception e) {
            LOGGER.warn("会话消息落库失败 role={} sessionId={}", role, sessionId, e);
        }
    }

    /**
     * 构造带上下文的检索词：识别出「再便宜点」这类追问时，拼接上一轮用户问题，
     * 使 HybridSearchService 的价格意图重排基于会话上下文生效。
     */
    private String buildEffectiveQuery(String question, List<AiChatMessage> history) {
        String lastUserQuestion = null;
        for (int i = history.size() - 1; i >= 0; i--) {
            AiChatMessage message = history.get(i);
            if (message != null && ROLE_USER.equals(message.getRole())
                    && message.getContent() != null && !message.getContent().trim().isEmpty()) {
                lastUserQuestion = message.getContent().trim();
                break;
            }
        }
        boolean followUp = question.length() <= 12
                || question.contains("再") || question.contains("更") || question.contains("便宜")
                || question.contains("还有") || question.contains("换") || question.contains("其他");
        if (followUp && lastUserQuestion != null && !lastUserQuestion.equals(question)) {
            return lastUserQuestion + " " + question;
        }
        return question;
    }

    private List<RecommendItemDTO> toRecommendItems(List<HybridItem> hits, int topN) {
        List<RecommendItemDTO> items = new ArrayList<>();
        if (hits == null || hits.isEmpty()) {
            return items;
        }
        for (HybridItem hit : hits) {
            if (hit == null || hit.getSkuId() == null) {
                continue;
            }
            items.add(RecommendItemDTO.builder()
                    .skuId(hit.getSkuId())
                    .reason(hit.getReason())
                    .score(hit.getScore())
                    .name(hit.getName())
                    .price(hit.getPrice())
                    .pic(hit.getPic())
                    .source(hit.getSource())
                    .build());
            if (items.size() >= topN) {
                break;
            }
        }
        return items;
    }

    private String composeAnswer(AiChatResponse gatewayResponse,
                                 List<RecommendItemDTO> items, boolean degraded) {
        String base = gatewayResponse.getAnswer() == null ? "" : gatewayResponse.getAnswer().trim();
        StringBuilder builder = new StringBuilder(base);
        if (items.isEmpty()) {
            builder.append(" 暂未检索到匹配商品，换个说法试试～");
        } else {
            builder.append(" 共为您找到 ").append(items.size()).append(" 件商品");
            if (degraded) {
                builder.append("（已启用降级检索）");
            }
            builder.append("，点击卡片可查看详情。");
        }
        return builder.toString();
    }

    /** sku_ids 列存 JSON 数组字符串，序列化失败退化为 [] */
    private String toSkuIdsJson(List<RecommendItemDTO> items) {
        List<Long> skuIds = new ArrayList<>();
        for (RecommendItemDTO item : items) {
            skuIds.add(item.getSkuId());
        }
        try {
            return objectMapper.writeValueAsString(skuIds);
        } catch (Exception e) {
            LOGGER.warn("推荐SKU列表序列化失败，落库为[]", e);
            return "[]";
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static int normalizeTopN(Integer topN) {
        if (topN == null || topN <= 0) {
            return DEFAULT_TOP_N;
        }
        return Math.min(topN, MAX_TOP_N);
    }
}
