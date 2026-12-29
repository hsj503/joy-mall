package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.client.KeywordRecallClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.domain.RecallItem;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.web.reactive.function.client.WebClient;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 用真实 {@link KeywordRecallClient} + 空 DB 结果这条生产路径断言降级三态，
 * 不再用 Mockito 直接 mock 出 emptyList 来凑覆盖率。
 *
 * <p>覆盖：无关关键词 → 真实召回为空 → 兜底池 keyword_search；
 * 真实模式连兜底池也为空 → empty_result；正常关键词 → 真实命中不得被标成降级。</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HybridSearchDegradationTest {

    @Mock
    private ProductLookupMapper productLookupMapper;
    @Mock
    private VectorStoreClient vectorStoreClient;

    private AiProperties properties;
    private KeywordRecallClient keywordRecallClient;
    private HybridSearchServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AiProperties();
        properties.getProvider().setMockMode(true);
        keywordRecallClient = new KeywordRecallClient(WebClient.builder().build(), properties,
                productLookupMapper);
        service = new HybridSearchServiceImpl(keywordRecallClient, vectorStoreClient, properties, productLookupMapper);
        when(productLookupMapper.searchByKeyword(any(), any(), anyInt()))
                .thenReturn(Collections.emptyList());
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(Collections.emptyList());
    }

    @Test
    void unrelatedKeywordShouldProduceEmptyRealRecallThenKeywordSearchFallback() {
        String unrelated = "zzzzqqqqxxxxnotexist9999";

        assertTrue(keywordRecallClient.recall(unrelated, 20).isEmpty(),
                "真实召回无命中必须返回空列表，不能拿兜底池冒充命中");

        HybridSearchResult result = service.search(unrelated, 5, 60);

        assertTrue(result.getDegraded());
        assertEquals("keyword_search", result.getSource());
        assertEquals(0, result.getEsCount());
        assertEquals(0, result.getVectorCount());
        assertFalse(result.getItems().isEmpty(), "mock-mode 兜底池仍要返回可演示结果");
        for (HybridItem item : result.getItems()) {
            assertEquals("keyword_search", item.getSource());
        }
    }

    @Test
    void realModeWithEmptyFallbackPoolShouldEndAtEmptyResult() {
        properties.getProvider().setMockMode(false);
        properties.getSearch().setBaseUrl("http://127.0.0.1:1");
        properties.getSearch().setTimeoutMs(200);

        HybridSearchResult result = service.search("zzzzqqqqxxxxnotexist9999", 5, 60);

        assertTrue(result.getDegraded());
        assertEquals("empty_result", result.getSource());
        assertTrue(result.getItems().isEmpty());
    }

    @Test
    void realKeywordHitsMustNotBeMarkedAsDegradedFallback() {
        when(productLookupMapper.searchByKeyword(any(), any(), anyInt()))
                .thenReturn(Arrays.asList(realItem(28L), realItem(27L), realItem(26L)));
        when(vectorStoreClient.search(anyString(), anyInt())).thenReturn(Collections.singletonList(
                new VectorStoreClient.VectorHit("[MOCK] sku", "[MOCK] vector hit", 0.8D)));

        HybridSearchResult result = service.search("手机", 3, 60);

        assertFalse(result.getDegraded());
        assertEquals("both", result.getSource());
        assertEquals(3, result.getItems().size());
        assertEquals(28L, result.getItems().get(0).getSkuId());
        for (HybridItem item : result.getItems()) {
            assertEquals("both", item.getSource());
        }
    }

    private static RecallItem realItem(Long skuId) {
        return RecallItem.builder()
                .skuId(skuId)
                .name("真实商品-" + skuId)
                .price(new BigDecimal("1999.00"))
                .pic("")
                .sale(10)
                .stock(20)
                .subTitle("")
                .build();
    }
}
