package com.macro.mall.ai.client;

import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.RecallItem;
import com.macro.mall.ai.mapper.ProductLookupMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class KeywordRecallClientTest {
    private final ProductLookupMapper products = mock(ProductLookupMapper.class);
    private final KeywordRecallClient client = new KeywordRecallClient(
            WebClient.builder().build(), new AiProperties(), products);

    @Test
    void namedModelIsNotReplacedByUnrelatedCategoryItems() {
        when(products.searchByKeyword("iPhone 17e", null, 3)).thenReturn(List.of(item(37)));
        assertEquals(List.of(37L), ids(client.recall("iPhone 17e，这款手机怎样？", 3)));
        verify(products, never()).searchByKeyword(eq("手机"), any(), anyInt());
    }

    @Test
    void exactCategoryIsQueriedOnceEvenWhenThereAreFewerHitsThanRequested() {
        when(products.searchByKeyword("手机", null, 10)).thenReturn(List.of(item(11)));

        assertEquals(List.of(11L), ids(client.recall(" 手机 ", 10)));

        verify(products).searchByKeyword("手机", null, 10);
        verifyNoMoreInteractions(products);
    }

    @Test
    void overlappingCategoryStillQueriesTheShorterTermAfterTheOriginal() {
        when(products.searchByKeyword("手机壳", null, 3)).thenReturn(List.of(item(41)));
        when(products.searchByKeyword("手机", null, 3)).thenReturn(List.of(item(42), item(41)));

        assertEquals(List.of(41L, 42L), ids(client.recall("手机壳", 3)));

        verify(products).searchByKeyword("手机壳", null, 3);
        verify(products).searchByKeyword("手机", null, 3);
        verifyNoMoreInteractions(products);
    }

    @Test
    void fullBudgetResultSkipsRemainingCategoriesAndUnfilteredQueries() {
        BigDecimal budget = BigDecimal.valueOf(2000);
        when(products.searchByKeyword("2000元手机", budget, 1)).thenReturn(List.of(item(21)));
        when(products.searchByKeyword("手机", budget, 1)).thenReturn(List.of(item(22)));

        assertEquals(List.of(21L), ids(client.recall("2000元手机", 1)));

        verify(products).searchByKeyword("2000元手机", budget, 1);
        verifyNoMoreInteractions(products);
    }

    @Test
    void partialBudgetResultsKeepPriorityAndFillOnlyWithDistinctProducts() {
        BigDecimal budget = BigDecimal.valueOf(2000);
        when(products.searchByKeyword("手机", budget, 2)).thenReturn(List.of(item(31)));
        when(products.searchByKeyword("2000元手机", null, 2)).thenReturn(List.of(item(31), item(32)));

        assertEquals(List.of(31L, 32L), ids(client.recall("2000元手机", 2)));

        verify(products).searchByKeyword("2000元手机", budget, 2);
        verify(products).searchByKeyword("手机", budget, 2);
        verify(products).searchByKeyword("2000元手机", null, 2);
        verifyNoMoreInteractions(products);
    }

    private static RecallItem item(long id) {
        return RecallItem.builder().skuId(id).name("手机 " + id).price(BigDecimal.valueOf(1500))
                .pic("product.jpg").sale(10).stock(5).subTitle("手机").build();
    }

    private static List<Long> ids(List<RecallItem> items) {
        return items.stream().map(RecallItem::getSkuId).toList();
    }
}
