package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.client.KeywordRecallClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.enums.FallbackEnum;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.domain.RecallItem;
import com.macro.mall.ai.service.HybridSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 混合检索实现：RRF（Reciprocal Rank Fusion）融合排序。
 *
 * <p>算法：对每个通道的排名 rank_i（从 1 开始）累加 1/(k+rank_i)，
 * 同一 SKU 跨通道命中时分数相加并标记 source=both；随后叠加
 * 极轻量的销量/库存加权（不超过 ±5%，RRF 项始终主导），最后按分数降序、
 * skuId 升序稳定排序。</p>
 *
 * <p>降级矩阵（§7.3 降级链：Dify 异常 → 关键词搜索 /esProduct/recall → 空结果兜底）：</p>
 * <ul>
 *   <li>关键词为空、向量有结果 → source=vector，degraded=true</li>
 *   <li>关键词有结果、向量为空 → source=es，degraded=true</li>
 *   <li>两路都为空 → 先降级为 {@link FallbackEnum#KEYWORD_SEARCH}（复用
 *       KeywordRecallClient → /esProduct/recall），保持 degraded=true</li>
 *   <li>关键词召回也失败 → 回落 {@link FallbackEnum#EMPTY_RESULT} 演示商品池，不抛异常</li>
 *   <li>mock-mode → 不发真实 HTTP，走 DB 兜底/演示池 + 向量 mock 重排，仍产出可演示结果</li>
 * </ul>
 */
@Service
public class HybridSearchServiceImpl implements HybridSearchService {

    private static final Logger LOGGER = LoggerFactory.getLogger(HybridSearchServiceImpl.class);
    private static final int RECALL_SIZE = 20;
    private static final int DEFAULT_TOP_N = 20;
    private static final int MAX_TOP_N = 50;
    private static final int DEFAULT_RRF_K = 60;
    private static final int MOCK_VECTOR_SIZE = 4;
    private static final Pattern PRICE_PATTERN = Pattern.compile("(\\d{3,6})\\s*元?");

    private final KeywordRecallClient keywordRecallClient;
    private final VectorStoreClient vectorStoreClient;
    private final AiProperties properties;

    public HybridSearchServiceImpl(KeywordRecallClient keywordRecallClient,
                                   VectorStoreClient vectorStoreClient,
                                   AiProperties properties) {
        this.keywordRecallClient = keywordRecallClient;
        this.vectorStoreClient = vectorStoreClient;
        this.properties = properties;
    }

    @Override
    public List<HybridItem> hybridSearch(String keyword, int topN, int rrfK) {
        return search(keyword, topN, rrfK).getItems();
    }

    @Override
    public HybridSearchResult search(String keyword, int topN, int rrfK) {
        String normalized = keyword == null ? "" : keyword.trim();
        int limit = normalizeTopN(topN);
        int k = rrfK <= 0 ? DEFAULT_RRF_K : rrfK;

        HybridSearchResult result = new HybridSearchResult();
        result.setKeyword(normalized);
        result.setRrfK(k);
        result.setRequestId(UUID.randomUUID().toString());

        List<RecallItem> esHits;
        try {
            esHits = applyIntent(keywordRecallClient.recall(normalized, RECALL_SIZE), normalized, limit);
        } catch (Exception e) {
            LOGGER.warn("关键词召回通道异常，按空通道降级 keyword={}", normalized, e);
            esHits = Collections.emptyList();
        }
        List<RecallItem> vectorHits = vectorRecall(normalized, esHits);

        boolean esDegraded = esHits.isEmpty();
        boolean vectorDegraded = vectorHits.isEmpty();

        List<HybridItem> fused = rrfFusion(esHits, vectorHits, k);
        String source;
        boolean degraded;
        if (fused.isEmpty()) {
            // 降级链：真实召回无命中 → 显式调用兜底池（KEYWORD_SEARCH）→ 池也空才 EMPTY_RESULT。
            // 兜底池结果一律 degraded=true，绝不冒充 source=both 的真实双路命中。
            List<RecallItem> pool = keywordFallbackHits(normalized, limit);
            if (!pool.isEmpty()) {
                fused = rrfFusion(pool, Collections.emptyList(), k);
                for (HybridItem item : fused) {
                    item.setSource(FallbackEnum.KEYWORD_SEARCH.getCode());
                    item.setReason("关键词召回降级，返回兜底推荐（非真实命中）");
                }
                source = FallbackEnum.KEYWORD_SEARCH.getCode();
                LOGGER.warn("混合检索真实召回为空，降级为关键词召回兜底 source={} keyword={}",
                        source, normalized);
            } else {
                source = FallbackEnum.EMPTY_RESULT.getCode();
                LOGGER.warn("关键词召回兜底池也为空，回落空结果 keyword={}", normalized);
            }
            degraded = true;
        } else {
            source = esDegraded ? "vector" : (vectorDegraded ? "es" : "both");
            degraded = esDegraded || vectorDegraded;
        }

        List<HybridItem> items = fused.size() > limit
                ? new ArrayList<>(fused.subList(0, limit)) : new ArrayList<>(fused);

        result.setItems(items);
        result.setSource(source);
        result.setDegraded(degraded);
        result.setEsCount(esHits.size());
        result.setVectorCount(vectorHits.size());
        result.setMessage(buildMessage(source, degraded, esHits.size(), vectorHits.size(), k));
        return result;
    }

    /**
     * 降级链第 1 级：显式调用 {@link KeywordRecallClient#fallbackHits} 兜底池。
     *
     * <p>与 {@code recall} 的真实召回严格分离：mock-mode 返回 [MOCK] 演示候选且不发
     * 真实 HTTP；真实模式用空关键词再查一次 /esProduct/recall 与 DB 热门商品。
     * 任何异常都返回空列表，由调用方回落 {@link FallbackEnum#EMPTY_RESULT}。</p>
     *
     * @param keyword 原始检索词
     * @param limit   条数上限
     * @return 兜底候选，失败时为空列表
     */
    private List<RecallItem> keywordFallbackHits(String keyword, int limit) {
        try {
            List<RecallItem> hits = keywordRecallClient.fallbackHits(keyword, limit);
            return hits == null ? Collections.<RecallItem>emptyList() : hits;
        } catch (Exception e) {
            LOGGER.warn("关键词召回兜底池失败，回落空结果兜底", e);
            return Collections.emptyList();
        }
    }

    /**
     * RRF 融合（包内可见，便于单元测试直接验证排序与去重）。
     *
     * @param esHits      关键词召回有序候选
     * @param vectorHits  向量召回有序候选
     * @param k           RRF 参数
     * @return 按融合分降序排列的去重命中列表
     */
    List<HybridItem> rrfFusion(List<RecallItem> esHits, List<RecallItem> vectorHits, int k) {
        Map<Long, FusionAccumulator> accumulator = new LinkedHashMap<>();
        accumulate(accumulator, esHits, k, true);
        accumulate(accumulator, vectorHits, k, false);

        List<HybridItem> items = new ArrayList<>(accumulator.size());
        for (FusionAccumulator acc : accumulator.values()) {
            String source = acc.inEs && acc.inVector ? "both" : (acc.inEs ? "es" : "vector");
            items.add(HybridItem.builder()
                    .skuId(acc.skuId)
                    .score(acc.score * businessWeight(acc))
                    .source(source)
                    .name(acc.best == null ? "" : nullToEmpty(acc.best.getName()))
                    .subTitle(acc.best == null ? "" : nullToEmpty(acc.best.getSubTitle()))
                    .price(acc.best == null ? null : acc.best.getPrice())
                    .pic(acc.best == null ? "" : nullToEmpty(acc.best.getPic()))
                    .reason(reasonOf(source))
                    .build());
        }
        items.sort(Comparator.comparing(HybridItem::getScore, Comparator.<Double>reverseOrder())
                .thenComparing(HybridItem::getSkuId,
                        Comparator.<Long>nullsLast(Comparator.<Long>naturalOrder())));
        return items;
    }

    private void accumulate(Map<Long, FusionAccumulator> accumulator, List<RecallItem> hits,
                            int k, boolean esChannel) {
        if (hits == null || hits.isEmpty()) {
            return;
        }
        for (int i = 0; i < hits.size(); i++) {
            RecallItem hit = hits.get(i);
            if (hit == null || hit.getSkuId() == null) {
                continue;
            }
            FusionAccumulator acc = accumulator.computeIfAbsent(
                    hit.getSkuId(), FusionAccumulator::new);
            acc.score += 1.0D / (k + i + 1);
            if (esChannel) {
                acc.inEs = true;
                acc.merge(hit);
            } else {
                acc.inVector = true;
                if (acc.best == null) {
                    acc.merge(hit);
                }
            }
        }
    }

    /**
     * 轻量业务加权：销量带来最多 +5%、缺货 -2%；RRF 项始终主导排序。
     * 无销量/库存字段时返回 1.0，保证纯 RRF 结果可精确复现。
     */
    private double businessWeight(FusionAccumulator acc) {
        if (acc.best == null) {
            return 1.0D;
        }
        double weight = 1.0D;
        Integer sale = acc.best.getSale();
        if (sale != null && sale > 0) {
            // 极小权重，确保扰动远小于相邻 RRF 名次差（~1/(k+r)-1/(k+r+1)）
            weight += Math.min(0.002D, sale / 10000000.0D);
        }
        Integer stock = acc.best.getStock();
        if (stock != null && stock <= 0) {
            weight -= 0.001D;
        }
        return weight;
    }

    /**
     * 向量召回：mock-mode 使用 VectorStoreClient 的 [MOCK] 命中作为开关，
     * 对同一候选池做逆序语义重排以演示跨通道重叠与 source=both；
     * 真实模式解析 VectorHit.id 中的 SKU ID。
     */
    private List<RecallItem> vectorRecall(String keyword, List<RecallItem> esHits) {
        List<VectorStoreClient.VectorHit> raw;
        try {
            raw = vectorStoreClient.search(keyword, RECALL_SIZE);
        } catch (Exception e) {
            LOGGER.warn("向量召回通道异常，按空通道降级 keyword={}", keyword, e);
            return Collections.emptyList();
        }
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }

        if (properties.getProvider().isMockMode()) {
            // 语义重排与关键词通道在同一候选池内对齐：既产生跨通道重叠的
            // source=both，又不破坏「预算内优先 / 更便宜优先」的意图排序
            int size = Math.min(esHits.size(), MOCK_VECTOR_SIZE);
            if (size == 0) {
                return Collections.emptyList();
            }
            return new ArrayList<>(esHits.subList(0, size));
        }

        List<RecallItem> items = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            VectorStoreClient.VectorHit hit = raw.get(i);
            if (hit == null) {
                continue;
            }
            RecallItem item = RecallItem.builder()
                    .skuId(resolveSkuId(hit.getId(), keyword, i))
                    .name(truncate(hit.getText(), 60))
                    .price(null)
                    .pic("")
                    .sale(null)
                    .stock(null)
                    .subTitle("语义向量召回")
                    .build();
            items.add(item);
        }
        return items;
    }

    /**
     * 会话上下文意图：识别「更便宜 / 低价 / 预算 N 元」，对关键词通道候选
     * 按价格升序重排（RRF 依赖排名，因此重排即等价于会话追问重新推荐）。
     */
    private List<RecallItem> applyIntent(List<RecallItem> hits, String keyword, int topN) {
        if (hits == null || hits.isEmpty()) {
            return Collections.emptyList();
        }
        BigDecimal maxPrice = parseMaxPrice(keyword);
        boolean cheaper = keyword.contains("便宜") || keyword.contains("低价")
                || keyword.contains("性价比");
        if (maxPrice == null && !cheaper) {
            return new ArrayList<>(hits);
        }

        // 预算内优先、预算外补齐，保证「2000元以内」也有足够商品卡；
        // 追问「再便宜点」时两段都按价格升序，实现基于会话上下文的重新排序。
        List<RecallItem> withinBudget = new ArrayList<>();
        List<RecallItem> overBudget = new ArrayList<>();
        for (RecallItem item : hits) {
            boolean over = maxPrice != null && item.getPrice() != null
                    && item.getPrice().compareTo(maxPrice) > 0;
            (over ? overBudget : withinBudget).add(item);
        }
        if (cheaper) {
            withinBudget.sort(priceComparator());
            overBudget.sort(priceComparator());
        }
        List<RecallItem> list = new ArrayList<>(withinBudget);
        list.addAll(overBudget);
        return list;
    }

    private static Comparator<RecallItem> priceComparator() {
        return Comparator.comparing(RecallItem::getPrice,
                        Comparator.<BigDecimal>nullsLast(Comparator.<BigDecimal>naturalOrder()))
                .thenComparing(RecallItem::getSkuId,
                        Comparator.<Long>nullsLast(Comparator.<Long>naturalOrder()));
    }

    private static BigDecimal parseMaxPrice(String keyword) {
        Matcher matcher = PRICE_PATTERN.matcher(keyword);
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

    private static Long resolveSkuId(String id, String keyword, int index) {
        if (id != null) {
            Matcher matcher = Pattern.compile("\\d+").matcher(id);
            if (matcher.find()) {
                try {
                    return Long.parseLong(matcher.group());
                } catch (NumberFormatException ignored) {
                    // 落到下面的确定性派生
                }
            }
        }
        int hash = (keyword == null ? 0 : keyword.hashCode()) + index * 7;
        return 1000L + Math.floorMod(hash, 900);
    }

    private static String reasonOf(String source) {
        switch (source) {
            case "both":
                return "关键词 + 语义双路命中，RRF 融合排序";
            case "es":
                return "关键词召回匹配";
            case "vector":
                return "语义向量召回匹配";
            default:
                return "混合检索推荐";
        }
    }

    private static String buildMessage(String source, boolean degraded, int esCount, int vectorCount, int k) {
        return String.format("source=%s, degraded=%s, esCount=%d, vectorCount=%d, rrfK=%d",
                source, degraded, esCount, vectorCount, k);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static int normalizeTopN(int topN) {
        if (topN <= 0) {
            return DEFAULT_TOP_N;
        }
        return Math.min(topN, MAX_TOP_N);
    }

    /** 单个 SKU 的跨通道分数累加器 */
    private static final class FusionAccumulator {
        private final Long skuId;
        private double score = 0.0D;
        private boolean inEs = false;
        private boolean inVector = false;
        private RecallItem best;

        private FusionAccumulator(Long skuId) {
            this.skuId = skuId;
        }

        private void merge(RecallItem hit) {
            if (hit == null) {
                return;
            }
            if (best == null || (best.getName() == null && hit.getName() != null)) {
                best = hit;
            }
        }
    }
}
