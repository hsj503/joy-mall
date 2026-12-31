package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.client.KeywordRecallClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.domain.RecallItem;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * T03 混合检索单元测试：RRF 融合排序正确性、跨通道去重、空结果、
 * 单路降级、价格意图重排、topN 截断与请求ID。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HybridSearchServiceImplTest {

    @Mock
    private KeywordRecallClient keywordRecallClient;
    @Mock
    private VectorStoreClient vectorStoreClient;
    @Mock
    private ProductLookupMapper products;

    private AiProperties properties;
    private HybridSearchServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AiProperties();
        properties.getProvider().setMockMode(true);
        service = new HybridSearchServiceImpl(keywordRecallClient, vectorStoreClient, properties, products);
    }

    @Test
    void rrfFusionShouldRankByReciprocalRankAndMarkBoth() {
        List<RecallItem> es = Arrays.asList(item(1L), item(2L), item(3L));
        List<RecallItem> vector = Arrays.asList(item(3L), item(4L));

        List<HybridItem> fused = service.rrfFusion(es, vector, 60);

        // 1,2,3 与 3,4 融合后去重为 4 个 SKU
        assertEquals(4, fused.size());
        // sku3 两路都命中：1/(60+3) + 1/(60+1) 最高
        assertEquals(3L, fused.get(0).getSkuId());
        assertEquals("both", fused.get(0).getSource());
        assertTrue(fused.get(0).getScore() > fused.get(1).getScore());
        // 单路命中的 source 标注
        assertEquals("es", fused.get(1).getSource());
        assertEquals("vector", fused.get(3).getSource());
    }

    @Test
    void rrfFusionShouldDeduplicateRepeatedHitsWithinSameChannel() {
        List<RecallItem> es = Arrays.asList(item(1L), item(1L), item(2L));
        List<RecallItem> vector = Collections.singletonList(item(1L));

        List<HybridItem> fused = service.rrfFusion(es, vector, 60);

        assertEquals(2, fused.size(), "同一 SKU 重复命中必须去重");
        assertEquals(1L, fused.get(0).getSkuId());
        assertEquals("both", fused.get(0).getSource());
        assertEquals("es", fused.get(1).getSource());
        assertEquals(2.0 / 61, fused.get(0).getScore(), 1e-10);
        assertEquals(1.0 / 62, fused.get(1).getScore(), 1e-10);
    }

    @Test
    void rrfFusionShouldRespectKParameter() {
        List<RecallItem> es = Arrays.asList(item(1L), item(2L));
        List<RecallItem> vector = Collections.singletonList(item(2L));

        List<HybridItem> smallK = service.rrfFusion(es, vector, 1);
        List<HybridItem> largeK = service.rrfFusion(es, vector, 60);

        assertTrue(smallK.get(0).getScore() > largeK.get(0).getScore(),
                "k 越小，1/(k+rank) 越大");
        assertEquals(2L, smallK.get(0).getSkuId());
        assertEquals(2L, largeK.get(0).getSkuId());
    }

    @Test
    void emptyVectorChannelShouldDegradeToEsOnly() {
        when(keywordRecallClient.recall(anyString(), anyInt()))
                .thenReturn(Arrays.asList(item(1L), item(2L), item(3L)));
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(Collections.emptyList());

        HybridSearchResult result = service.search("手机", 3, 60);

        assertTrue(result.getDegraded());
        assertEquals("es", result.getSource());
        assertEquals(3, result.getItems().size());
        assertEquals(3, result.getEsCount());
        assertEquals(0, result.getVectorCount());
        for (HybridItem item : result.getItems()) {
            assertEquals("es", item.getSource());
        }
    }

    @Test
    void emptyKeywordChannelShouldDegradeToVectorOnly() {
        // 非 mock 模式走真实 VectorHit 解析，可单独构造向量通道
        properties.getProvider().setMockMode(false);
        when(keywordRecallClient.recall(anyString(), anyInt())).thenReturn(Collections.emptyList());
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(Arrays.asList(
                new VectorStoreClient.VectorHit("101", "语义命中A", 0.9D),
                new VectorStoreClient.VectorHit("102", "语义命中B", 0.8D)));
        when(products.findPublishedByIds(List.of(101L, 102L))).thenReturn(List.of(item(102L), item(101L)));

        HybridSearchResult result = service.search("拍照", 5, 60);

        assertTrue(result.getDegraded());
        assertEquals("vector", result.getSource());
        assertEquals(2, result.getItems().size());
        assertEquals(0, result.getEsCount());
        assertEquals(2, result.getVectorCount());
        assertEquals(101L, result.getItems().get(0).getSkuId());
        assertEquals("vector", result.getItems().get(0).getSource());
        assertEquals("商品-101", result.getItems().get(0).getName());
        assertTrue(result.getItems().get(0).isCatalogVerified());
    }

    @Test
    void publishedProductsSqlExcludesDeletedAndUnpublishedRowsAndBindsEachProductId() {
        Configuration configuration = new Configuration();
        configuration.addMapper(ProductLookupMapper.class);
        var sql = configuration.getMappedStatement(ProductLookupMapper.class.getName() + ".findPublishedByIds")
                .getBoundSql(Map.of("ids", List.of(1L, 2L)));
        String query = sql.getSql().replaceAll("\\s+", " ");
        assertTrue(query.contains("FROM pms_product WHERE delete_status = 0 AND publish_status = 1 AND id IN"));
        assertEquals(2, sql.getParameterMappings().size());
    }

    @Test
    void realChannelsShareOneLookupAndNeverUseStaleMissingOrMalformedResults() {
        properties.getProvider().setMockMode(false);
        when(keywordRecallClient.recall("通勤", 20)).thenReturn(Arrays.asList(
                item(3L), item(3L), item(4L), item(0L), item(-1L), null));
        when(vectorStoreClient.search("通勤", 20)).thenReturn(Arrays.asList(
                vector("doc-4"), vector("5-abc"), vector("0"), vector("-5"), vector("+5"), vector("06"),
                vector(" 7"), vector("9223372036854775808"), vector(null), null,
                vector("5"), vector("3"), vector("3"), vector("6")));
        RecallItem current = RecallItem.builder().skuId(3L).name("现售商品").subTitle("公开参数")
                .pic("current.jpg").price(BigDecimal.TEN).stock(0).sale(100).build();
        // 4 已删除、5 已下架，都不会出现在回查结果中。
        when(products.findPublishedByIds(List.of(3L, 4L, 5L, 6L))).thenReturn(List.of(item(6L), current));

        HybridSearchResult result = service.search("通勤", 5, 60);

        verify(products).findPublishedByIds(List.of(3L, 4L, 5L, 6L));
        verifyNoMoreInteractions(products);
        assertEquals(1, result.getEsCount());
        assertEquals(2, result.getVectorCount());
        assertEquals(List.of(3L, 6L), result.getItems().stream().map(HybridItem::getSkuId).toList());
        HybridItem both = result.getItems().get(0);
        assertEquals("both", both.getSource());
        assertEquals("现售商品", both.getName());
        assertEquals("公开参数", both.getSubTitle());
        assertEquals("current.jpg", both.getPic());
        assertEquals(BigDecimal.TEN, both.getPrice());
        assertEquals(2.0 / 61 * (1 + 100.0 / 10000000 - 0.001), both.getScore(), 1e-10);
    }

    @Test
    void combineChannelsBeforeReadingSkuOptionsAndFilterBeforeTruncating() {
        properties.getProvider().setMockMode(false);
        when(keywordRecallClient.recall("512GB平板", 20)).thenReturn(List.of(item(1L), item(2L)));
        when(vectorStoreClient.search("512GB平板", 20)).thenReturn(List.of(vector("2")));
        List<Long> ids = List.of(1L, 2L);
        when(products.findPublishedByIds(ids)).thenReturn(List.of(
                product(1L, "平板电脑", "2399"), product(2L, "平板电脑", "3399")));
        when(products.findSkuSpecsByProductIds(ids)).thenReturn(List.of(
                RecallItem.builder().skuId(1L).skuSpecs("[\"[{\\\"value\\\":\\\"128G\\\"}]\"]").build(),
                RecallItem.builder().skuId(2L).skuSpecs("[\"[{\\\"value\\\":\\\"512G\\\"}]\"]").build()));
        HybridSearchResult result = service.search("512GB平板", 1, 60);
        assertEquals(1, result.getEsCount());
        assertEquals("both", result.getSource());
        assertEquals(2L, result.getItems().get(0).getSkuId());
        verify(products).findPublishedByIds(ids);
        verify(products).findSkuSpecsByProductIds(ids);
        verifyNoMoreInteractions(products);
    }

    @Test
    void qdrantScoresArePrunedOnlyAfterRemovingHiddenOrOverBudgetProducts() {
        properties.getProvider().setMockMode(false);
        properties.getVector().setEnabled(true);
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(List.of(
                new VectorStoreClient.VectorHit("1", "", 0.83),
                new VectorStoreClient.VectorHit("2", "", 0.75),
                new VectorStoreClient.VectorHit("3", "", 0.73),
                new VectorStoreClient.VectorHit("4", "", 0.46),
                new VectorStoreClient.VectorHit("5", "", 0.45)));
        when(products.findPublishedByIds(List.of(1L, 2L, 3L, 4L, 5L))).thenReturn(List.of(
                pricedItem(2L, "2500"), pricedItem(3L, "2400"),
                pricedItem(4L, "1899"), pricedItem(5L, "999")));
        assertEquals(List.of(2L, 3L), service.search("通勤", 5, 60).getItems().stream()
                .map(HybridItem::getSkuId).toList());
        assertEquals(List.of(4L), service.search("通勤，预算2000元", 5, 60).getItems().stream()
                .map(HybridItem::getSkuId).toList());
    }

    @Test
    void lookupFailureCannotExposeAnIndexSnapshotOrUnverifiedFallback() {
        properties.getProvider().setMockMode(false);
        when(keywordRecallClient.recall("出行", 20)).thenReturn(List.of(item(1L)));
        when(vectorStoreClient.search("出行", 20)).thenReturn(List.of(vector("1")));
        when(products.findPublishedByIds(List.of(1L))).thenThrow(new IllegalStateException("db down"));

        HybridSearchResult result = service.search("出行", 3, 60);

        assertTrue(result.getDegraded());
        assertEquals("empty_result", result.getSource());
        assertTrue(result.getItems().isEmpty());
        verify(keywordRecallClient, never()).fallbackHits(anyString(), anyInt());
    }

    @Test
    void emptySearchDoesNotInventMatchesFromThePopularPool() {
        properties.getProvider().setMockMode(false);
        for (String query : List.of("出行", "扫地机器人", "三星手机", "1000元以内的笔记本")) {
            HybridSearchResult result = service.search(query, 3, 60);
            assertTrue(result.getItems().isEmpty());
            assertEquals("empty_result", result.getSource());
        }
        verify(keywordRecallClient, never()).fallbackHits(anyString(), anyInt());
    }

    @Test
    void explicitBrowsingFallbackIsAlsoHydratedAndNotCountedAsARealMatch() {
        properties.getProvider().setMockMode(false);
        when(keywordRecallClient.fallbackHits("随便看看", 3)).thenReturn(List.of(item(3L), item(4L)));
        when(products.findPublishedByIds(List.of(3L, 4L))).thenReturn(List.of(pricedItem(4L, "2999")));

        HybridSearchResult result = service.search("随便看看", 3, 60);

        assertEquals("keyword_search", result.getSource());
        assertEquals(0, result.getEsCount());
        assertEquals(1, result.getItems().size());
        assertEquals(new BigDecimal("2999"), result.getItems().get(0).getPrice());
        assertEquals("keyword_search", result.getItems().get(0).getSource());
        assertFalse(result.getItems().get(0).isCatalogVerified());
    }

    @Test
    void explicitModelFiltersBothChannelsBeforeRrfAndDoesNotGuessFromDocumentText() {
        properties.getProvider().setMockMode(false);
        when(keywordRecallClient.recall(anyString(), anyInt())).thenReturn(List.of(item(29L), item(37L)));
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(List.of(vector("29"), vector("35")));
        when(products.findPublishedByIds(List.of(29L, 37L, 35L))).thenReturn(List.of(
                product(29L, "Apple iPhone 17 256GB 智能手机", "5999"),
                product(37L, "Apple iPhone 17e 256GB 智能手机", "4499"),
                product(35L, "AirPods 5 无线耳机", "999")));

        HybridSearchResult result = service.search("iPhone 17e，这款手机怎样？", 1, 60);
        assertEquals(1, result.getEsCount());
        assertEquals(0, result.getVectorCount());
        assertEquals(37L, result.getItems().get(0).getSkuId());
        assertEquals(29L, service.search("iPhone17", 1, 60).getItems().get(0).getSkuId());
        assertTrue(service.search("iPhone 17 Pro", 3, 60).getItems().isEmpty());
        assertTrue(service.search("预算4000元的 iPhone 17e", 3, 60).getItems().isEmpty());
        verify(keywordRecallClient, never()).fallbackHits(anyString(), anyInt());
    }

    @Test
    void realBudgetAndCategoryAreAppliedToCurrentProductDataBeforeTakingTopN() {
        properties.getProvider().setMockMode(false);
        when(keywordRecallClient.recall(anyString(), anyInt())).thenReturn(List.of(item(1L), item(2L)));
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(List.of(vector("1"), vector("3")));
        when(products.findPublishedByIds(List.of(1L, 2L, 3L))).thenReturn(List.of(
                product(1L, "旗舰手机", "5999"), product(2L, "智能手机", "1999"),
                product(3L, "无线耳机", "999")));

        HybridSearchResult result = service.search("2000元以内的拍照手机", 1, 60);

        assertEquals(2L, result.getItems().get(0).getSkuId());
        assertEquals("es", result.getSource());
        assertTrue(service.search("预算1000元的手机", 3, 60).getItems().isEmpty());
        assertEquals(List.of(2L), service.search("2000元手机", 3, 60).getItems().stream()
                .map(HybridItem::getSkuId).toList());
        assertTrue(service.search("256GB手机", 3, 60).getItems().isEmpty(), "没有容量依据不能推荐");
        assertEquals(2, service.search("手机", 3, 60).getItems().size());
        assertTrue(service.search("2000元以上的手机", 3, 60).getItems().stream()
                .anyMatch(item -> item.getSkuId().equals(1L)));
        verify(keywordRecallClient, never()).fallbackHits(anyString(), anyInt());
    }

    @Test
    void searchShouldLimitTopNAndCarryMetadata() {
        when(keywordRecallClient.recall(anyString(), anyInt()))
                .thenReturn(Arrays.asList(item(1L), item(2L), item(3L), item(4L), item(5L)));
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(Collections.singletonList(
                new VectorStoreClient.VectorHit("[MOCK] sku", "[MOCK] vector hit", 0.8D)));

        HybridSearchResult result = service.search("手机", 3, 60);

        assertEquals(3, result.getItems().size());
        assertEquals(60, result.getRrfK());
        assertNotNull(result.getRequestId());
        assertFalse(result.getRequestId().isEmpty());
        assertEquals("both", result.getSource());
        assertFalse(result.getDegraded());
    }

    @Test
    void mockPriceIntentShouldReorderCandidatesByPriceAndStillFillWithHigherPricedProducts() {
        when(keywordRecallClient.recall(anyString(), anyInt())).thenReturn(Arrays.asList(
                pricedItem(1L, "4999.00"), pricedItem(2L, "1999.00"), pricedItem(3L, "2999.00")));
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(Collections.emptyList());

        HybridSearchResult result = service.search("2000 元以内拍照手机 再便宜点", 3, 60);

        assertEquals(3, result.getItems().size());
        assertEquals(new BigDecimal("1999.00"), result.getItems().get(0).getPrice());
        assertEquals(new BigDecimal("2999.00"), result.getItems().get(1).getPrice());
    }

    @Test
    void hybridSearchSignatureShouldReturnFusedItems() {
        when(keywordRecallClient.recall(anyString(), anyInt()))
                .thenReturn(Arrays.asList(item(7L), item(8L)));
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(Collections.emptyList());

        List<HybridItem> items = service.hybridSearch("手机", 2, 60);

        assertEquals(2, items.size());
        assertEquals(7L, items.get(0).getSkuId());
    }

    private static RecallItem item(Long skuId) {
        return RecallItem.builder()
                .skuId(skuId)
                .name("商品-" + skuId)
                .price(new BigDecimal("1999.00"))
                .pic("")
                .sale(null)
                .stock(null)
                .subTitle("")
                .build();
    }

    private static VectorStoreClient.VectorHit vector(String id) {
        return new VectorStoreClient.VectorHit(id, "iPhone 17e 文档文本", 0.9D);
    }

    private static RecallItem product(long id, String name, String price) {
        return RecallItem.builder().skuId(id).name(name).price(new BigDecimal(price)).build();
    }

    private static RecallItem pricedItem(Long skuId, String price) {
        return RecallItem.builder()
                .skuId(skuId)
                .name("商品-" + skuId)
                .price(new BigDecimal(price))
                .pic("")
                .sale(0)
                .stock(10)
                .subTitle("")
                .build();
    }
}
