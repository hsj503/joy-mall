package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.client.KeywordRecallClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.domain.RecallItem;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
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

    private AiProperties properties;
    private HybridSearchServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AiProperties();
        properties.getProvider().setMockMode(true);
        service = new HybridSearchServiceImpl(keywordRecallClient, vectorStoreClient, properties);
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

        HybridSearchResult result = service.search("拍照", 5, 60);

        assertTrue(result.getDegraded());
        assertEquals("vector", result.getSource());
        assertEquals(2, result.getItems().size());
        assertEquals(0, result.getEsCount());
        assertEquals(2, result.getVectorCount());
        assertEquals(101L, result.getItems().get(0).getSkuId());
        assertEquals("vector", result.getItems().get(0).getSource());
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
    void priceIntentShouldReorderCandidatesByPrice() {
        properties.getProvider().setMockMode(false);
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
