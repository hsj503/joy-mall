package com.macro.mall.ai.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.client.KeywordRecallClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.domain.AiChatSession;
import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.domain.RecallItem;
import com.macro.mall.ai.gateway.AiGateway;
import com.macro.mall.ai.mapper.AiChatMessageMapper;
import com.macro.mall.ai.mapper.AiChatSessionMapper;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import com.macro.mall.ai.service.HybridSearchService;
import com.macro.mall.ai.service.HelpCenter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.http.HttpStatus;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiChatCatalogTest {
    private final ObjectMapper json = new ObjectMapper();
    private final AiGateway gateway = mock(AiGateway.class);
    private final AiChatSessionMapper sessions = mock(AiChatSessionMapper.class);
    private final AiChatMessageMapper messages = mock(AiChatMessageMapper.class);
    private final HybridSearchService search = mock(HybridSearchService.class);
    private final HelpCenter help = mock(HelpCenter.class);
    private final AiChatServiceImpl service = new AiChatServiceImpl(gateway, search, sessions, messages, help);

    @BeforeEach
    void configure() {
        AiChatResponse reply = new AiChatResponse();
        reply.setProvider("deepseek");
        reply.setGatewaySource("provider");
        reply.setAnswer("可查看下方商品卡片。");
        when(gateway.chat(any())).thenReturn(reply);
    }

    @Test
    void exactSearchMissUsesBudgetedDatabaseCategoryWithoutNetwork() throws Exception {
        AiProperties properties = new AiProperties();
        properties.getProvider().setMockMode(false);
        WebClient web = WebClient.builder().exchangeFunction(req -> Mono.just(
                ClientResponse.create(HttpStatus.OK).body("{\"data\":[]}").build())).build();
        ProductLookupMapper products = mock(ProductLookupMapper.class);
        RecallItem phone = RecallItem.builder().skuId(8L).name("手机 A").price(new BigDecimal("4999.00"))
                .subTitle("人像模式").pic("private-link").build();
        RecallItem expensive = RecallItem.builder().skuId(9L).name("手机 B").price(BigDecimal.valueOf(6000)).build();
        when(products.searchByKeyword("手机", BigDecimal.valueOf(5000), 20)).thenReturn(List.of(phone));
        when(products.searchByKeyword("手机", null, 20)).thenReturn(List.of(expensive));
        when(products.findPublishedByIds(List.of(8L, 9L))).thenReturn(List.of(phone, expensive));
        HybridSearchService hybrid = new HybridSearchServiceImpl(new KeywordRecallClient(web, properties, products),
                mock(VectorStoreClient.class), properties, products);
        AiChatRequest request = json.readValue("""
                {"question":"5000元以内的拍照手机","memberId":123,"catalogContext":"fake"}
                """, AiChatRequest.class);
        assertNull(request.getCatalogContext());
        request.setCatalogContext("fake");
        assertFalse(json.valueToTree(request).has("catalogContext"));

        AiChatResponse response = new AiChatServiceImpl(gateway, hybrid, sessions, messages, help).chat(request);

        assertEquals("可查看下方商品卡片。", response.getAnswer());
        assertEquals(1, response.getItems().size());
        assertEquals(8L, response.getItems().get(0).getSkuId());
        assertEquals("es", response.getSearchSource());
        assertTrue(response.getDegraded());
        assertEquals("provider", response.getGatewaySource());
        AiChatRequest input = captured();
        assertEquals(request.getMemberId(), input.getMemberId());
        assertNull(input.getSessionId());
        assertEquals(request.getQuestion(), input.getQuestion());
        assertEquals(json.readTree("""
                {"maxPrice":5000,"items":[{"skuId":8,"name":"手机 A","price":4999.00,"subTitle":"人像模式"}]}
                """), json.readTree(input.getCatalogContext()));
    }

    @Test
    void vectorOnlyRecallUsesTheSameVerifiedProductForDirectModelAndCard() throws Exception {
        AiProperties properties = new AiProperties();
        properties.getProvider().setMockMode(false);
        ProductLookupMapper products = mock(ProductLookupMapper.class);
        KeywordRecallClient keyword = mock(KeywordRecallClient.class);
        VectorStoreClient vector = mock(VectorStoreClient.class);
        String query = "地铁通勤想安静听歌";
        when(vector.search(query, 20)).thenReturn(List.of(
                new VectorStoreClient.VectorHit("44", "不可发送的向量原文", 0.92D),
                new VectorStoreClient.VectorHit("45", "已下架", 0.90D)));
        when(products.findPublishedByIds(List.of(44L, 45L))).thenReturn(List.of(
                RecallItem.builder().skuId(44L).name("AirPods Pro 3 无线耳机").price(BigDecimal.valueOf(1899))
                        .pic("card.jpg").subTitle("入耳式降噪耳机").stock(12).sale(40).build()));
        HybridSearchService hybrid = new HybridSearchServiceImpl(keyword, vector, properties, products);
        AiChatRequest request = new AiChatRequest();
        request.setQuestion(query);

        AiChatResponse response = new AiChatServiceImpl(gateway, hybrid, sessions, messages, help).chat(request);

        assertTrue(response.getDegraded());
        assertEquals("vector", response.getSearchSource());
        assertEquals(1, response.getItems().size());
        assertEquals(44L, response.getItems().get(0).getSkuId());
        assertEquals("card.jpg", response.getItems().get(0).getPic());
        assertEquals("vector", response.getItems().get(0).getSource());
        assertEquals(json.readTree("""
                {"items":[{"skuId":44,"name":"AirPods Pro 3 无线耳机","price":1899,"subTitle":"入耳式降噪耳机"}]}
                """), json.readTree(captured().getCatalogContext()));
    }

    @Test
    void emptyCatalogIsFinalEvenWhenAnUnrelatedPopularProductIsAvailable() throws Exception {
        HybridSearchResult empty = new HybridSearchResult();
        empty.setDegraded(true);
        empty.setSource("empty_result");
        String query = "推荐预算1000元以内的手机";
        when(search.search(query, 3, 60)).thenReturn(empty);
        AiChatRequest request = new AiChatRequest();
        request.setQuestion(query);

        AiChatResponse response = service.chat(request);

        assertTrue(response.getItems().isEmpty());
        assertEquals("empty_result", response.getSearchSource());
        verify(search, never()).search(eq(""), anyInt(), anyInt());
        AiChatRequest input = captured();
        assertTrue(input.isNoMatches());
        assertEquals(json.readTree("{\"maxPrice\":1000,\"items\":[]}"), json.readTree(input.getCatalogContext()));
    }

    @Test
    void followUpPreservesBothPriceBoundsWithoutForwardingHistory() throws Exception {
        AiChatSession session = new AiChatSession();
        session.setMemberId(42L);
        when(sessions.selectById(22L)).thenReturn(session);
        when(messages.latestUserQuestion(22L)).thenReturn("只给家人买，预算3000到5000元的手机");
        HybridSearchResult result = new HybridSearchResult();
        result.setItems(List.of(HybridItem.builder().source("vector").skuId(2L).name("手机")
                .catalogVerified(true).price(BigDecimal.TEN).build()));
        when(search.search("3000 元以上5000 元以内手机 还有呢", 3, 60)).thenReturn(result);
        AiChatRequest request = new AiChatRequest();
        request.setSessionId(22L);
        request.setMemberId(42L);
        request.setQuestion("还有呢");
        assertTrue(service.chat(request).getItems().isEmpty());
        assertEquals(json.readTree("""
                {"minPrice":3000,"maxPrice":5000,"items":[]}
                """), json.readTree(captured().getCatalogContext()));
    }

    @Test
    void followUpReusesBrandButDoesNotIncludeRawHistory() {
        AiChatSession session = new AiChatSession();
        session.setMemberId(42L);
        when(sessions.selectById(22L)).thenReturn(session);
        when(messages.latestUserQuestion(22L)).thenReturn("家里用的华为手机，预算四千元");
        when(search.search("4000 元以内huawei 手机 再便宜点", 3, 60)).thenReturn(new HybridSearchResult());
        AiChatRequest request = new AiChatRequest();
        request.setQuestion("再便宜点");
        request.setSessionId(22L);
        request.setMemberId(42L);
        service.chat(request);
        verify(search).search("4000 元以内huawei 手机 再便宜点", 3, 60);
    }

    @Test
    void followUpUsesOnlyShoppingTermsAndNeverForwardsSessionHistory() throws Exception {
        AiChatSession session = new AiChatSession();
        session.setMemberId(42L);
        when(sessions.selectById(22L)).thenReturn(session);
        when(messages.latestUserQuestion(22L)).thenReturn("电话 13800000000，5000元以内的拍照手机");
        HybridSearchResult result = new HybridSearchResult();
        result.setItems(List.of(HybridItem.builder().source("es").skuId(2L).name("手机")
                .catalogVerified(true).price(BigDecimal.TEN).build()));
        when(search.search("5000 元以内拍照手机 再便宜点", 3, 60)).thenReturn(result);
        AiChatRequest request = new AiChatRequest();
        request.setSessionId(22L);
        request.setMemberId(42L);
        request.setQuestion("再便宜点");

        service.chat(request);

        AiChatRequest input = captured();
        assertEquals("再便宜点", input.getQuestion());
        assertNull(input.getSessionId());
        assertFalse(input.getCatalogContext().contains("13800000000"));
        assertEquals(5000, json.readTree(input.getCatalogContext()).path("maxPrice").asInt());
        verify(search).search("5000 元以内拍照手机 再便宜点", 3, 60);
    }

    @Test
    void foreignSessionAndUnverifiedProductsAreExcluded() throws Exception {
        AiChatSession session = new AiChatSession();
        session.setMemberId(7L);
        when(sessions.selectById(22L)).thenReturn(session);
        HybridSearchResult result = new HybridSearchResult();
        result.setItems(List.of(HybridItem.builder().skuId(1L).source("vector").name("文档").price(BigDecimal.TEN).build(),
                HybridItem.builder().skuId(2L).source("both").name("[MOCK] 手机").build(),
                HybridItem.builder().skuId(3L).source("keyword_search").name("热门兜底").build()));
        when(search.search("换一款", 3, 60)).thenReturn(result);
        AiChatRequest request = new AiChatRequest();
        request.setQuestion("换一款");
        request.setSessionId(22L);
        request.setMemberId(42L);

        AiChatResponse response = service.chat(request);

        assertNotEquals(22L, response.getSessionId());
        verify(messages, never()).latestUserQuestion(anyLong());
        assertTrue(response.getItems().isEmpty());
        assertEquals("empty_result", response.getSource());
        assertEquals(json.readTree("{\"items\":[]}"), json.readTree(captured().getCatalogContext()));
    }

    @Test
    void boundedJsonKeepsOnlyWholeProductsInRankOrder() throws Exception {
        HybridSearchResult result = new HybridSearchResult();
        result.setItems(LongStream.rangeClosed(1, 20).mapToObj(id -> HybridItem.builder().skuId(id).source("both")
                .catalogVerified(true).name("手机".repeat(300)).subTitle("\"".repeat(1000))
                .price(BigDecimal.ONE).build()).toList());
        assertFalse(json.valueToTree(result.getItems().get(0)).has("catalogVerified"));
        when(search.search("手机", 20, 60)).thenReturn(result);
        AiChatRequest request = new AiChatRequest();
        request.setQuestion("手机");
        request.setTopN(20);

        AiChatResponse response = service.chat(request);

        String context = captured().getCatalogContext();
        assertTrue(context.length() <= 4096);
        JsonNode items = json.readTree(context).path("items");
        assertFalse(items.isEmpty());
        assertEquals(response.getItems().size(), items.size());
        for (int i = 0; i < items.size(); i++) {
            assertEquals(i + 1, items.get(i).path("skuId").asInt());
        }
    }

    private AiChatRequest captured() {
        ArgumentCaptor<AiChatRequest> input = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(gateway).chat(input.capture());
        return input.getValue();
    }
}
