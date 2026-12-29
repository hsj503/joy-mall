package com.macro.mall.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.RecallItem;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 关键词召回通道客户端。
 *
 * <p>{@link #recall(String, int)} 只做「真实召回」：非 mock-mode 调用 mall-search 的
 * 内部接口 {@code POST /esProduct/recall}（带独立 HTTP 超时），失败或空结果降级为
 * DB 兜底；mock-mode 不发任何真实 HTTP，直接走 DB 兜底。
 * <strong>真实召回无命中时返回空列表</strong>，由上层显式切换到降级链，
 * 绝不用演示候选冒充真实命中（§7.3）。</p>
 *
 * <p>{@link #fallbackHits(String, int)} 是独立的「兜底池」入口，只由上层在
 * 判定降级后显式调用：mock-mode 返回 {@link DemoProductCatalog} 演示候选，
 * 真实模式用空关键词再查一次 /esProduct/recall 与 DB 热门商品，
 * 仍为空则返回空列表让上层回落 {@code empty_result}。</p>
 */
@Component
public class KeywordRecallClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(KeywordRecallClient.class);
    private static final int MAX_LIMIT = 50;
    private static final String CHAT_SOURCE = "es";
    // 在中文问句中优先提取「iPhone 17e」一类带数字的具体型号，避免回退成无关的品类热门商品。
    private static final java.util.regex.Pattern MODEL_NAME = java.util.regex.Pattern.compile(
            "(?i)[a-z][a-z0-9-]{1,24}(?:[ \\t]+[a-z0-9-]{1,24}){0,4}");
    /** 从自然语言中提取的品类词，用于 DB 兜底 LIKE 检索 */
    private static final List<String> CATEGORY_TOKENS = List.of(
            "手机", "电脑", "笔记本", "平板", "电视", "相机", "手表", "耳机",
            "服饰", "鞋", "箱包", "家电", "手机壳", "充电器");
    /** 预算意图：从自然语言中提取价格上限 */
    private static final java.util.regex.Pattern BUDGET_PATTERN =
            java.util.regex.Pattern.compile("(\\d{3,6})\\s*元?");

    private final WebClient webClient;
    private final AiProperties properties;
    private final ProductLookupMapper productLookupMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KeywordRecallClient(@Qualifier("aiWebClient") WebClient webClient,
                               AiProperties properties,
                               ProductLookupMapper productLookupMapper) {
        this.webClient = webClient;
        this.properties = properties;
        this.productLookupMapper = productLookupMapper;
    }

    /**
     * 真实关键词召回：只返回 ES / DB 真正命中的商品。
     *
     * @param keyword 检索关键词，可为空
     * @param topN    条数上限
     * @return 真实命中候选；无命中或任一级异常时返回空列表，交由上层降级
     */
    public List<RecallItem> recall(String keyword, int topN) {
        int limit = normalizeLimit(topN);
        String safeKeyword = keyword == null ? "" : keyword.trim();

        if (!properties.getProvider().isMockMode()) {
            List<RecallItem> fromEs = recallFromSearchService(safeKeyword, limit);
            if (!fromEs.isEmpty()) {
                return fromEs;
            }
            LOGGER.warn("关键词召回无结果，降级为DB兜底 keyword={}", safeKeyword);
        }

        List<RecallItem> fromDb = recallFromDatabase(safeKeyword, limit);
        if (fromDb.isEmpty()) {
            LOGGER.warn("真实召回无命中，交由上层降级 keyword={}", safeKeyword);
        }
        return fromDb;
    }

    /**
     * 降级专用兜底池，仅由上层在判定 degraded 后调用。
     *
     * <p>mock-mode 返回 [MOCK] 演示候选（不发 HTTP）；真实模式先用空关键词
     * 再查一次 mall-search 的关键词召回，再退到 DB 热门商品；
     * 全都为空时返回空列表，让上层回落 {@code empty_result}。</p>
     *
     * @param keyword 原始检索词，用于演示池确定性轮转
     * @param topN    条数上限
     * @return 兜底候选；可能为空
     */
    public List<RecallItem> fallbackHits(String keyword, int topN) {
        int limit = normalizeLimit(topN);
        if (properties.getProvider().isMockMode()) {
            return DemoProductCatalog.mockHits(keyword, limit);
        }
        List<RecallItem> fromEs = recallFromSearchService("", limit);
        if (!fromEs.isEmpty()) {
            return fromEs;
        }
        return hotProducts(limit);
    }

    /** 供上层标注召回通道名称 */
    public String channel() {
        return CHAT_SOURCE;
    }

    private List<RecallItem> recallFromSearchService(String keyword, int limit) {
        AiProperties.Search search = properties.getSearch();
        String encoded = URLEncoder.encode(keyword, StandardCharsets.UTF_8);
        String uriText = search.getBaseUrl() + search.getRecallPath()
                + "?keyword=" + encoded + "&topN=" + limit;
        try {
            String body = webClient.post()
                    .uri(URI.create(uriText))
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofMillis(Math.max(1, search.getTimeoutMs())))
                    .block();
            return parseResponse(body);
        } catch (Exception e) {
            LOGGER.warn("mall-search关键词召回失败，降级为DB兜底 uri={}", uriText, e);
            return Collections.emptyList();
        }
    }

    /**
     * DB 真实召回：先按预算内商品查（识别「2000 元以内」），再按品类词补齐。
     * 自然语言长句往往无法 LIKE 命中，因此依次尝试原词 → 品类词，按 skuId 去重。
     * <strong>不再用空关键词取全量热门商品补齐</strong>，否则无关关键词会被
     * 热门商品伪装成真实命中，降级链永远不可达。
     */
    private List<RecallItem> recallFromDatabase(String keyword, int limit) {
        List<String> candidates = keywordCandidates(keyword);
        BigDecimal budget = parseBudget(keyword);
        List<RecallItem> collected = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();

        if (budget != null) {
            for (String candidate : candidates) {
                queryAndAppend(candidate, budget, limit, collected, seen);
                if (collected.size() >= limit) {
                    return collected;
                }
            }
        }
        for (String candidate : candidates) {
            queryAndAppend(candidate, null, limit, collected, seen);
            if (collected.size() >= limit) {
                break;
            }
        }
        return collected;
    }

    /** 降级兜底池专用：按销量取真实热门商品，仍为空则返回空列表 */
    private List<RecallItem> hotProducts(int limit) {
        List<RecallItem> collected = new ArrayList<>();
        queryAndAppend("", null, limit, collected, new java.util.HashSet<>());
        return collected;
    }

    private void queryAndAppend(String keyword, BigDecimal budget, int limit,
                                List<RecallItem> collected, java.util.Set<Long> seen) {
        try {
            List<RecallItem> rows = productLookupMapper.searchByKeyword(keyword, budget, limit);
            if (rows == null) {
                return;
            }
            for (RecallItem row : rows) {
                if (row != null && row.getSkuId() != null && seen.add(row.getSkuId())) {
                    collected.add(row);
                    if (collected.size() >= limit) {
                        return;
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warn("商品DB兜底查询失败 keyword={} budget={}", keyword, budget, e);
        }
    }

    private static BigDecimal parseBudget(String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return null;
        }
        java.util.regex.Matcher matcher = BUDGET_PATTERN.matcher(keyword);
        if (!matcher.find()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(matcher.group(1));
            return value.compareTo(new BigDecimal("100")) >= 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static List<String> keywordCandidates(String keyword) {
        List<String> candidates = new ArrayList<>();
        if (keyword == null || keyword.isEmpty()) {
            return candidates;
        }
        candidates.add(keyword);
        java.util.regex.Matcher model = MODEL_NAME.matcher(keyword);
        while (model.find() && candidates.size() < 4) {
            String name = model.group();
            if (name.chars().anyMatch(Character::isDigit) && !candidates.contains(name)) {
                candidates.add(name);
            }
        }
        if (candidates.size() > 1) {
            return candidates;
        }
        for (String category : CATEGORY_TOKENS) {
            if (!keyword.equals(category) && keyword.contains(category)) {
                candidates.add(category);
            }
        }
        return candidates;
    }

    private List<RecallItem> parseResponse(String body) {
        if (body == null || body.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode data = root.path("data");
            if (!data.isArray()) {
                return Collections.emptyList();
            }
            List<RecallItem> items = new ArrayList<>();
            for (JsonNode node : data) {
                RecallItem item = new RecallItem();
                item.setSkuId(readLong(node, "skuId", readLong(node, "id", null)));
                item.setName(readText(node, "name"));
                item.setPrice(readDecimal(node, "price"));
                item.setPic(readText(node, "pic"));
                item.setSale(readInt(node, "sale"));
                item.setStock(readInt(node, "stock"));
                item.setSubTitle(readText(node, "subTitle"));
                if (item.getSkuId() != null) {
                    items.add(item);
                }
            }
            return items;
        } catch (Exception e) {
            LOGGER.warn("关键词召回响应解析失败", e);
            return Collections.emptyList();
        }
    }

    private static Long readLong(JsonNode node, String field, Long defaultValue) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value.asText().trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static Integer readInt(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isNumber()) {
            return null;
        }
        return value.intValue();
    }

    private static BigDecimal readDecimal(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        try {
            return new BigDecimal(value.asText().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String readText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText();
    }

    private static int normalizeLimit(int topN) {
        if (topN <= 0) {
            return 20;
        }
        return Math.min(topN, MAX_LIMIT);
    }
}
