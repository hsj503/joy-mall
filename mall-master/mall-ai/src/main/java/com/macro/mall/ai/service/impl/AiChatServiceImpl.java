package com.macro.mall.ai.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.macro.mall.ai.domain.AiChatMessage;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.domain.AiChatSession;
import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.domain.ProductSearchIntent;
import com.macro.mall.ai.domain.RecommendItemDTO;
import com.macro.mall.ai.enums.FallbackEnum;
import com.macro.mall.ai.enums.ProviderEnum;
import com.macro.mall.ai.gateway.AiGateway;
import com.macro.mall.ai.mapper.AiChatMessageMapper;
import com.macro.mall.ai.mapper.AiChatSessionMapper;
import com.macro.mall.ai.service.AiChatService;
import com.macro.mall.ai.service.HelpCenter;
import com.macro.mall.ai.service.HybridSearchService;
import com.macro.mall.common.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 智能导购编排实现。
 *
 * <p>链路：会话创建/续接 → 构造检索词 → HybridSearchService 产出推荐商品 →
 * AiGateway 根据本轮候选生成话术（8s 超时/降级/日志）→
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
    private static final int MAX_CATALOG_LENGTH = 4096;
    private static final long FALLBACK_SESSION_ID = 0L;
    private static final long ANONYMOUS_MEMBER_ID = 0L;
    private static final String ROLE_USER = "user";
    private static final String ROLE_ASSISTANT = "assistant";

    private final AiGateway aiGateway;
    private final HelpCenter help;
    private final HybridSearchService hybridSearchService;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AiChatServiceImpl(AiGateway aiGateway,
                             HybridSearchService hybridSearchService,
                             AiChatSessionMapper aiChatSessionMapper,
                             AiChatMessageMapper aiChatMessageMapper,
                             HelpCenter help) {
        this.aiGateway = aiGateway;
        this.hybridSearchService = hybridSearchService;
        this.aiChatSessionMapper = aiChatSessionMapper;
        this.aiChatMessageMapper = aiChatMessageMapper;
        this.help = help;
    }

    @Override
    public AiChatResponse chat(AiChatRequest request) {
        AiChatResponse response = new AiChatResponse();
        // 参数校验统一在 AiChatController 完成（返回 A0004/10004），
        // 此处不再保留被 @Valid 拦截成死代码的空参分支。
        String question = request.getQuestion().trim();
        int topN = normalizeTopN(request.getTopN());
        Long memberId = request.getMemberId() == null ? ANONYMOUS_MEMBER_ID : request.getMemberId();

        // 先分流，避免把订单号、联系方式、售后咨询送进商品搜索或购物模型。
        if (request.isHelpOnly() || help.supports(question)) {
            AiChatResponse reply = help.answer(question);
            String topic = reply.getCitations().isEmpty() ? "售后与服务咨询" : reply.getCitations().get(0).title();
            Long id = resolveSession(request.getSessionId(), memberId, topic);
            saveMessage(id, ROLE_USER, topic, null);
            saveMessage(id, ROLE_ASSISTANT, reply.getAnswer(), "[]");
            reply.setSessionId(id);
            return reply;
        }

        Long sessionId = resolveSession(request.getSessionId(), memberId, question);
        String effectiveQuery = sessionId > 0 && sessionId.equals(request.getSessionId())
                ? buildEffectiveQuery(question, sessionId) : question;
        saveMessage(sessionId, ROLE_USER, question, null);

        ProductSearchIntent intent = ProductSearchIntent.parse(effectiveQuery);
        HybridSearchResult hybrid = callHybridSearch(effectiveQuery, topN);
        Catalog catalog = buildCatalog(intent, hybrid, topN);
        AiChatRequest gatewayRequest = new AiChatRequest();
        gatewayRequest.setQuestion(question);
        // 保留 Dify 原有 user 标识。直连模型仅接收当前问题与下方商品清单。
        gatewayRequest.setMemberId(request.getMemberId());
        gatewayRequest.setCatalogContext(catalog.context());
        gatewayRequest.setNoMatches(hybrid.getItems().isEmpty());
        AiChatResponse gatewayResponse = callGateway(gatewayRequest);
        ProviderEnum provider = ProviderEnum.fromCode(gatewayResponse.getProvider());
        boolean direct = provider != null && provider.isDirectModel();
        List<RecommendItemDTO> items = toRecommendItems(direct ? catalog.hits() : hybrid.getItems(), topN);

        boolean degraded = Boolean.TRUE.equals(gatewayResponse.getDegraded())
                || Boolean.TRUE.equals(hybrid.getDegraded()) || (direct && items.isEmpty());
        // §7.3 降级链：Dify 异常 → 关键词搜索(/esProduct/recall, keyword_search)
        // → 空结果兜底(empty_result)。degraded=true 时统一透传预留枚举值，
        // 通道级细节保留在 gatewaySource / searchSource 供前端与压测识别。
        String source = !degraded ? hybrid.getSource()
                : (items.isEmpty() ? FallbackEnum.EMPTY_RESULT.getCode()
                        : FallbackEnum.KEYWORD_SEARCH.getCode());
        String answer = direct || gatewayRequest.isNoMatches()
                ? gatewayResponse.getAnswer() : composeAnswer(gatewayResponse, items, degraded);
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
        fallback.setAnswer("AI 导购暂时不可用，已切换为商品检索。");
        fallback.setDegraded(true);
        fallback.setSource(FallbackEnum.KEYWORD_SEARCH.getCode());
        fallback.setProvider(ProviderEnum.LOCAL.getCode());
        fallback.setGatewaySource(FallbackEnum.KEYWORD_SEARCH.getCode());
        fallback.setItems(new ArrayList<>());
        return fallback;
    }

    /**
     * 检索服务已处理无命中和回查失败，空结果不能再用热门商品覆盖。
     * 只有服务异常或返回 null，并且用户明确想随便看看时才尝试一次热门兜底。
     */
    private HybridSearchResult callHybridSearch(String keyword, int topN) {
        HybridSearchResult result = null;
        try {
            result = hybridSearchService.search(keyword, topN, DEFAULT_RRF_K);
        } catch (Exception e) {
            LOGGER.warn("混合检索异常，尝试关键词召回降级 keyword={}", keyword, e);
        }
        if (result != null && result.getItems() != null) {
            return result;
        }
        HybridSearchResult keywordFallback = ProductSearchIntent.allowsPopular(keyword) ? keywordRecallFallback(topN) : null;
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
        if (sessionId != null && sessionId > 0) {
            try {
                AiChatSession existing = aiChatSessionMapper.selectById(sessionId);
                if (existing != null && memberId.equals(existing.getMemberId())) {
                    return sessionId;
                }
            } catch (Exception e) {
                LOGGER.warn("查询会话失败，按新会话继续", e);
            }
        }
        Long created = insertSession(memberId, truncate(question, MAX_TITLE_LENGTH));
        return created != null ? created : FALLBACK_SESSION_ID;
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
        if (sessionId <= 0) {
            return;
        }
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
     * 追问只复用可识别的选购条件，避免把上一条用户消息发给外部向量服务。
     */
    private String buildEffectiveQuery(String question, Long sessionId) {
        boolean followUp = question.length() <= 12
                || question.contains("再") || question.contains("更") || question.contains("便宜")
                || question.contains("还有") || question.contains("换") || question.contains("其他");
        if (!followUp) {
            return question;
        }
        try {
            String previous = aiChatMessageMapper.latestUserQuestion(sessionId);
            if (previous != null && !previous.trim().equals(question)) {
                String category = ProductSearchIntent.categoryOf(previous);
                ProductSearchIntent current = ProductSearchIntent.parse(question);
                if (category != null && current.category() == null && current.models().isEmpty()) {
                    ProductSearchIntent prior = ProductSearchIntent.parse(previous);
                    String bounds = "";
                    if (current.minPrice() == null && current.maxPrice() == null) {
                        if (prior.minPrice() != null) bounds += prior.minPrice() + " 元以上";
                        if (prior.maxPrice() != null) bounds += prior.maxPrice() + " 元以内";
                    }
                    String brand = current.brand() == null && prior.brand() != null ? prior.brand() + " " : "";
                    return bounds + brand
                            + (previous.contains("拍照") ? "拍照" : "") + category + " " + question;
                }
            }
        } catch (Exception e) {
            LOGGER.warn("查询上一条用户提问失败，按当前问题检索 sessionId={}", sessionId, e);
        }
        return question;
    }

    private record Catalog(String context, List<HybridItem> hits) {}

    /** 仅提供本轮回查过的商品公开字段。向量独立命中同样可用，热门兜底不进入清单。 */
    private Catalog buildCatalog(ProductSearchIntent intent, HybridSearchResult result, int topN) {
        ObjectNode context = objectMapper.createObjectNode();
        BigDecimal budget = intent.maxPrice();
        if (intent.minPrice() != null) context.put("minPrice", intent.minPrice());
        if (budget != null) {
            context.put("maxPrice", budget);
        }
        ArrayNode items = context.putArray("items");
        List<HybridItem> hits = new ArrayList<>();
        int remaining = MAX_CATALOG_LENGTH - context.toString().length();
        if (FallbackEnum.KEYWORD_SEARCH.getCode().equals(result.getSource())) {
            return new Catalog(context.toString(), hits);
        }
        for (HybridItem hit : result.getItems()) {
            if (hit == null || !hit.isCatalogVerified() || hit.getSkuId() == null || hit.getSkuId() <= 0
                    || !("es".equals(hit.getSource()) || "both".equals(hit.getSource()) || "vector".equals(hit.getSource()))
                    || hit.getName() == null || hit.getName().isBlank() || hit.getName().contains("[MOCK]")
                    || hit.getPrice() == null || (budget != null && hit.getPrice().compareTo(budget) > 0)
                    || (intent.minPrice() != null && hit.getPrice().compareTo(intent.minPrice()) < 0)) {
                continue;
            }
            ObjectNode item = objectMapper.createObjectNode();
            item.put("skuId", hit.getSkuId());
            item.put("name", truncate(hit.getName(), 100));
            item.put("price", hit.getPrice());
            item.put("subTitle", truncate(hit.getSubTitle(), 160));
            remaining -= item.toString().length() + 1;
            if (remaining < 0) {
                break;
            }
            items.add(item);
            hits.add(hit);
            if (hits.size() == topN) {
                break;
            }
        }
        return new Catalog(context.toString(), hits);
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
