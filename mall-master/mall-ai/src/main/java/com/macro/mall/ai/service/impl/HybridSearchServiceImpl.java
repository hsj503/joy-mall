package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.client.KeywordRecallClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.domain.ProductSearchIntent;
import com.macro.mall.ai.domain.RecallItem;
import com.macro.mall.ai.enums.FallbackEnum;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import com.macro.mall.ai.service.HybridSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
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
 *   <li>真实检索两路都为空且用户明确想随便逛逛 → 尝试 {@link FallbackEnum#KEYWORD_SEARCH} 兜底池</li>
 *   <li>无符合条件的上架商品或回查失败 → {@link FallbackEnum#EMPTY_RESULT}</li>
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
    private static final double STRONG_MATCH = 0.50;
    private static final double MAX_SCORE_GAP = 0.06;
    private static final Pattern PRODUCT_ID = Pattern.compile("[1-9][0-9]{0,18}");

    private final KeywordRecallClient keywordRecallClient;
    private final VectorStoreClient vectorStoreClient;
    private final AiProperties properties;
    private final ProductLookupMapper productLookup;

    public HybridSearchServiceImpl(KeywordRecallClient keywordRecallClient,
                                   VectorStoreClient vectorStoreClient,
                                   AiProperties properties,
                                   ProductLookupMapper productLookup) {
        this.keywordRecallClient = keywordRecallClient;
        this.vectorStoreClient = vectorStoreClient;
        this.properties = properties;
        this.productLookup = productLookup;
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

        boolean mock = properties.getProvider().isMockMode();
        ProductSearchIntent intent = ProductSearchIntent.parse(normalized);
        List<RecallItem> esHits;
        try {
            esHits = keywordRecallClient.recall(normalized, RECALL_SIZE);
            if (esHits == null) {
                esHits = Collections.emptyList();
            }
        } catch (Exception e) {
            LOGGER.warn("关键词召回通道异常，按空通道降级 keyword={}", normalized, e);
            esHits = Collections.emptyList();
        }
        if (mock) {
            esHits = orderByIntent(esHits, intent);
        }
        List<RecallItem> vectorHits = vectorRecall(normalized, esHits);
        boolean fallback = esHits.isEmpty() && vectorHits.isEmpty();
        if (fallback && (mock || ProductSearchIntent.allowsPopular(normalized))) {
            esHits = keywordFallbackHits(normalized, limit);
        }
        if (!mock) {
            // 合并两路候选后批量回查，不因筛选后为空而放宽条件。
            Map<Long, RecallItem> catalog = publishedProducts(esHits, vectorHits, intent);
            esHits = orderByIntent(hydrate(esHits, catalog), intent);
            if (properties.getVector().isEnabled()) {
                vectorHits = relevantVectors(vectorHits, catalog);
            }
            vectorHits = orderByIntent(hydrate(vectorHits, catalog), intent);
        }
        List<HybridItem> fused = rrfFusion(esHits, vectorHits, k);
        String source;
        if (fused.isEmpty()) {
            source = FallbackEnum.EMPTY_RESULT.getCode();
        } else if (fallback) {
            source = FallbackEnum.KEYWORD_SEARCH.getCode();
            esHits = Collections.emptyList(); // 热门兜底不计入真实召回数
            for (HybridItem item : fused) {
                item.setSource(source);
                item.setReason("关键词召回降级，返回兜底推荐（非真实命中）");
            }
        } else {
            source = esHits.isEmpty() ? "vector" : (vectorHits.isEmpty() ? "es" : "both");
            fused.forEach(item -> item.setCatalogVerified(!mock));
        }
        boolean degraded = esHits.isEmpty() || vectorHits.isEmpty();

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

    private Map<Long, RecallItem> publishedProducts(List<RecallItem> es, List<RecallItem> vector,
                                                   ProductSearchIntent intent) {
        Set<Long> ids = new LinkedHashSet<>();
        for (List<RecallItem> channel : List.of(es, vector)) {
            for (RecallItem hit : channel) {
                if (hit != null && hit.getSkuId() != null && hit.getSkuId() > 0) {
                    ids.add(hit.getSkuId());
                }
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, RecallItem> catalog = new LinkedHashMap<>();
        try {
            List<RecallItem> current = productLookup.findPublishedByIds(List.copyOf(ids));
            if (intent.needsSkuOptions() && !current.isEmpty()) {
                Map<Long, String> options = new LinkedHashMap<>();
                for (RecallItem sku : productLookup.findSkuSpecsByProductIds(List.copyOf(ids))) {
                    options.put(sku.getSkuId(), sku.getSkuSpecs());
                }
                for (RecallItem row : current) {
                    if (row != null) row.setSkuSpecs(options.get(row.getSkuId()));
                }
            }
            for (RecallItem row : current) {
                if (row != null && ids.contains(row.getSkuId()) && row.getName() != null
                        && !row.getName().isBlank() && row.getPrice() != null && row.getPrice().signum() >= 0
                        && intent.matches(row)) {
                    catalog.put(row.getSkuId(), row);
                }
            }
        } catch (Exception e) {
            LOGGER.warn("商品回查失败，丢弃未经核实的候选 type={}", e.getClass().getSimpleName());
            return Map.of();
        }
        return catalog;
    }

    /** 保持每个通道的原始排名，剔除已删除、下架、重复或不符合本轮条件的商品。 */
    private static List<RecallItem> hydrate(List<RecallItem> hits, Map<Long, RecallItem> catalog) {
        return hits.stream().filter(Objects::nonNull).map(RecallItem::getSkuId).filter(Objects::nonNull).distinct()
                .map(catalog::get).filter(Objects::nonNull).toList();
    }

    /** BGE-M3 余弦分按降序返回。以首个上架且满足选购条件的商品为基准，弱匹配只取首项。 */
    private static List<RecallItem> relevantVectors(List<RecallItem> hits, Map<Long, RecallItem> catalog) {
        List<RecallItem> selected = new ArrayList<>();
        double floor = 0;
        for (RecallItem hit : hits) {
            if (!catalog.containsKey(hit.getSkuId()) || hit.getVectorScore() == null) continue;
            double score = hit.getVectorScore();
            if (selected.isEmpty()) {
                floor = score - MAX_SCORE_GAP;
            } else if (score < floor || score < STRONG_MATCH) {
                break;
            }
            selected.add(hit);
        }
        return selected;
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
        int rank = 0;
        for (RecallItem hit : hits) {
            if (hit == null || hit.getSkuId() == null || hit.getSkuId() <= 0) {
                continue;
            }
            FusionAccumulator acc = accumulator.computeIfAbsent(
                    hit.getSkuId(), FusionAccumulator::new);
            if (esChannel ? acc.inEs : acc.inVector) {
                continue;
            }
            acc.score += 1.0D / (k + (double) ++rank);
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
     * 轻量业务加权：销量带来最多 +0.2%、缺货 -0.1%；RRF 项始终主导排序。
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
     * 对同一候选池做语义重排以演示跨通道重叠与 source=both；
     * 真实模式仅接收规范的正整数商品 ID，不解析文档文本或从文档 ID 派生商品。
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
        for (VectorStoreClient.VectorHit hit : raw) {
            if (hit == null || hit.getId() == null || !PRODUCT_ID.matcher(hit.getId()).matches()) {
                continue;
            }
            try {
                items.add(RecallItem.builder().skuId(Long.parseLong(hit.getId())).vectorScore(hit.getScore()).build());
            } catch (NumberFormatException ignored) {
                // 超过 BIGINT 正数范围。
            }
        }
        return items;
    }

    /** 真实商品已经按预算过滤。演示模式仍保留原来的预算内优先、预算外补齐。 */
    private static List<RecallItem> orderByIntent(List<RecallItem> hits, ProductSearchIntent intent) {
        if (intent.cheaper()) {
            return hits.stream().sorted(Comparator.comparing(RecallItem::getPrice,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(RecallItem::getSkuId)).toList();
        }
        if (intent.maxPrice() != null) {
            return hits.stream().sorted(Comparator.comparing(item -> item.getPrice() != null
                    && item.getPrice().compareTo(intent.maxPrice()) > 0)).toList();
        }
        return hits;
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
