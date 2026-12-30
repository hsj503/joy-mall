package com.macro.mall.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.client.HelpVectorClient;
import com.macro.mall.ai.client.VectorStoreClient.VectorHit;
import com.macro.mall.ai.controller.HelpController;
import com.macro.mall.ai.domain.AiChatMessage;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.domain.AiChatSession;
import com.macro.mall.ai.domain.HelpCitation;
import com.macro.mall.ai.gateway.AiGateway;
import com.macro.mall.ai.mapper.AiChatMessageMapper;
import com.macro.mall.ai.mapper.AiChatSessionMapper;
import com.macro.mall.ai.service.impl.AiChatServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HelpCenterTest {
    private static final ClassPathResource SOURCE = new ClassPathResource("help/articles.json");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PARAPHRASE = "包裹走到哪一步了";
    private final HelpVectorClient vectors = mock(HelpVectorClient.class);
    private final AiGateway gateway = mock(AiGateway.class);
    private final HybridSearchService products = mock(HybridSearchService.class);
    private final AiChatSessionMapper sessions = mock(AiChatSessionMapper.class);
    private final AiChatMessageMapper messages = mock(AiChatMessageMapper.class);
    private HelpCenter help;

    @BeforeEach
    void setUp() throws IOException {
        help = new HelpCenter(SOURCE, vectors, gateway);
        when(gateway.help(any(HelpCitation.class), anyString())).thenAnswer(call -> {
            AiChatResponse reply = new AiChatResponse();
            reply.setAnswer(call.getArgument(0, HelpCitation.class).content());
            return reply;
        });
    }

    @Test
    void publicArticlesExposeOnlyIdTitleAndOriginalContent() throws IOException {
        JsonNode source = corpus();
        JsonNode data = JSON.readTree(JSON.writeValueAsBytes(new HelpController(help).articles())).path("data");
        assertTrue(data.isArray());
        assertTrue(data.size() >= 10);
        assertEquals(source.size(), data.size());
        for (int i = 0; i < source.size(); i++) {
            assertEquals(3, data.get(i).size());
            for (String key : List.of("id", "title", "content")) {
                assertEquals(source.get(i).get(key), data.get(i).get(key), key);
            }
        }
        verifyNoInteractions(vectors, gateway);
    }

    @Test
    void everyTitleAndTermRoutesToItsOwnArticleOrExplicitlyDeclines() throws IOException {
        for (JsonNode entry : corpus()) {
            checkRoute(entry, entry.get("title").asText());
            for (JsonNode term : entry.get("terms")) {
                checkRoute(entry, term.asText());
            }
        }
    }

    private void checkRoute(JsonNode entry, String phrase) {
        // 歧义词可在帮助中心直接查询，在普通聊天里需要明确的操作上下文。
        if (!Set.of("颜色", "型号", "取消").contains(phrase)) {
            assertTrue(help.supports(phrase), phrase);
        }
        AiChatResponse reply = help.answer(phrase);
        if ("unavailable".equals(entry.get("topic").asText())) {
            assertUnanswered(reply);
        } else {
            assertEquals(List.of(article(entry.get("id").asLong())), reply.getCitations(), phrase);
            assertEquals("help_keyword", reply.getSearchSource(), phrase);
        }
    }

    @Test
    void distinguishesShoppingFromSupportInOrdinaryChat() {
        for (String question : List.of("2000 元以内拍照手机", "预算3000-5000元", "推荐不同颜色的耳机", "这个型号还有更便宜的吗", "取消")) {
            assertFalse(help.supports(question), question);
        }
        for (String question : List.of("怎么选颜色", "如何选择型号", "还没付款的订单能取消吗", "查 物 流", "包裹寄出了吗")) {
            assertTrue(help.supports(question), question);
        }
        verifyNoInteractions(vectors, gateway);
    }

    @ParameterizedTest
    @ValueSource(strings = {"退货运费谁出", "订单取消后退款多久到账", "手机保修几年", "七天无理由换货吗",
            "物流几天能送达", "订单什么时候发货", "快递明天能到吗", "已付款还能修改收货地址吗",
            "快递还有多少天能送到", "谁承担运费", "运费怎么算", "下单后怎么改收件人"})
    void unsupportedPoliciesAndTimelinesNeverReachRetrievalOrGeneration(String question) {
        assertTrue(help.supports(question));
        assertUnanswered(help.answer(question));
        verifyNoInteractions(vectors, gateway);
    }

    @Test
    void specificActionOutranksGenericOrderTerms() {
        when(vectors.enabled()).thenReturn(true);
        when(vectors.search(anyString(), anyInt())).thenReturn(List.of(new VectorHit("1", "", 0.86)));
        assertGrounded(help.answer("我的订单在哪查物流"), article(8), "help_keyword");
        assertGrounded(help.answer("订单号123456的配送进度"), article(8), "help_keyword");
        assertGrounded(help.answer("怎么取消我的订单"), article(5), "help_keyword");
    }

    @Test
    void syncIndexesAllAvailableArticlesAndExcludesThePolicyNotice() {
        when(vectors.enabled()).thenReturn(true);
        help.sync();

        verify(vectors).sync(argThat(texts -> !texts.containsKey(7L) && texts.size() == help.articles().size() - 1
                && help.articles().stream().filter(article -> article.id() != 7L).allMatch(article -> {
                    String text = texts.getOrDefault(article.id(), "");
                    return text.contains(article.title()) && text.contains(article.content()) && !text.contains(".vue");
                })));
    }

    @Test
    void vectorOnlyMatchUsesTheCurrentArticleAndIgnoresVectorPayload() {
        when(vectors.enabled()).thenReturn(true);
        when(vectors.search(PARAPHRASE, 3)).thenReturn(List.of(new VectorHit("8", "保证今天送达", 0.91)));

        AiChatResponse reply = help.answer(PARAPHRASE);

        assertGrounded(reply, article(8), "help_vector");
        assertFalse(reply.getDegraded());
        verify(gateway).help(article(8), "");
        verifyNoMoreInteractions(gateway);
    }

    @ParameterizedTest
    @CsvSource({"999999, 0.99", "7, 0.99", "8, 0.61", "8, NaN", "8, Infinity"})
    void unknownUnavailableWeakAndInvalidVectorHitsCannotAnswer(String id, double score) {
        when(vectors.enabled()).thenReturn(true);
        when(vectors.search(PARAPHRASE, 3)).thenReturn(List.of(new VectorHit(id, "保证今天送达", score)));

        assertUnanswered(help.answer(PARAPHRASE));

        verify(vectors).search(PARAPHRASE, 3);
        verifyNoInteractions(gateway);
    }

    @Test
    void vectorOutageKeepsKeywordCitationAndMarksDegradation() {
        when(vectors.enabled()).thenReturn(true);
        when(vectors.search(anyString(), anyInt())).thenThrow(new IllegalStateException("offline"));

        AiChatResponse reply = help.answer("在哪查快递单号");

        assertGrounded(reply, article(8), "help_keyword");
        assertTrue(reply.getDegraded());
        assertUnanswered(help.answer(PARAPHRASE));
        verify(gateway, times(1)).help(eq(article(8)), anyString());
        verifyNoMoreInteractions(gateway);
    }

    @Test
    void chatRoutesBeforeShoppingAndOnlyPassesReviewedTermsAndContentToTheGateway() {
        when(vectors.enabled()).thenReturn(true);
        when(vectors.search("请问订单状态", 3)).thenReturn(List.of(new VectorHit("1", "无关信息", 0.83)));

        AiChatResponse reply = chat("请问订单状态 123456", false);

        assertGrounded(reply, article(1), "help_hybrid");
        verify(vectors).search("请问订单状态", 3);
        verify(gateway).help(article(1), "订单状态");
        verifyNoMoreInteractions(gateway);
        verifyStoredTopic(article(1).title(), reply);
    }

    @ParameterizedTest
    @ValueSource(strings = {"我的手机号是 13800000000，帮我查一下", "138 0000 0000", "138-0000-0000",
            "编号 123456789012 到哪了", "请问订单状态 1234567890123", "联系我 buyer@example.org", "１２３４５６７８"})
    void sensitiveFollowUpInOrdinaryChatStaysLocalAndDoesNotSaveRawText(String question) {
        assertTrue(help.supports(question));
        AiChatResponse reply = chat(question, false);
        assertUnanswered(reply);
        assertTrue(reply.getAnswer().contains("请勿发送"));
        verifyNoInteractions(vectors, gateway);
        verifyStoredTopic("售后与服务咨询", reply);
    }

    @Test
    void helpOnlyNeverFallsThroughToShoppingEvenWithoutAHelpIntent() {
        String question = "推荐一款拍照手机";
        assertFalse(help.supports(question));
        AiChatResponse reply = chat(question, true);

        assertUnanswered(reply);
        verifyNoInteractions(gateway);
        verifyStoredTopic("售后与服务咨询", reply);
    }

    private AiChatResponse chat(String question, boolean helpOnly) {
        when(sessions.insert(any())).thenAnswer(call -> {
            call.getArgument(0, AiChatSession.class).setId(42L);
            return 1;
        });
        AiChatRequest request = new AiChatRequest();
        request.setQuestion(question);
        request.setHelpOnly(helpOnly);
        AiChatResponse reply = new AiChatServiceImpl(gateway, products, sessions, messages, help).chat(request);
        verifyNoInteractions(products);
        assertEquals(42L, reply.getSessionId());
        return reply;
    }

    private void verifyStoredTopic(String topic, AiChatResponse reply) {
        verify(sessions).insert(argThat(session -> topic.equals(session.getTitle())));
        ArgumentCaptor<AiChatMessage> saved = ArgumentCaptor.forClass(AiChatMessage.class);
        verify(messages, times(2)).insert(saved.capture());
        assertEquals(List.of(topic, reply.getAnswer()), saved.getAllValues().stream().map(AiChatMessage::getContent).toList());
        assertEquals("[]", saved.getAllValues().get(1).getSkuIds());
    }

    private static void assertGrounded(AiChatResponse reply, HelpCitation expected, String searchSource) {
        assertEquals("help", reply.getSource());
        assertEquals(searchSource, reply.getSearchSource());
        assertEquals(List.of(expected), reply.getCitations());
        assertEquals(expected.content(), reply.getAnswer());
        assertTrue(reply.getItems().isEmpty());
        assertFalse(reply.getRequestId().isBlank());
    }

    private static void assertUnanswered(AiChatResponse reply) {
        assertEquals("help_unanswered", reply.getSource());
        assertEquals("help_none", reply.getSearchSource());
        assertEquals("local", reply.getProvider());
        assertTrue(reply.getCitations().isEmpty());
        assertTrue(reply.getItems().isEmpty());
        assertFalse(reply.getAnswer().isBlank());
        assertFalse(reply.getRequestId().isBlank());
    }

    private HelpCitation article(long id) {
        return help.articles().stream().filter(article -> article.id() == id).findFirst().orElseThrow();
    }

    private static JsonNode corpus() throws IOException {
        try (InputStream input = SOURCE.getInputStream()) {
            return JSON.readTree(input);
        }
    }
}
