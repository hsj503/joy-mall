package com.macro.mall.ai.service;

import com.macro.mall.ai.client.QdrantClient;
import com.macro.mall.ai.domain.VectorCatalogProduct;
import com.macro.mall.ai.mapper.VectorCatalogMapper;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductVectorIndexerTest {
    private final QdrantClient qdrant = mock(QdrantClient.class);
    private final VectorCatalogMapper catalog = mock(VectorCatalogMapper.class);
    private final ProductVectorIndexer indexer = new ProductVectorIndexer(qdrant, catalog);

    @Test
    void disabledSkipsBothStores() {
        indexer.sync();

        verify(qdrant).enabled();
        verifyNoMoreInteractions(qdrant);
        verifyNoInteractions(catalog);
    }

    @Test
    void unchangedCatalogSkipsWritesAfterNormalizingText() throws Exception {
        when(qdrant.enabled()).thenReturn(true);
        when(qdrant.fingerprints()).thenReturn(Map.of(7L, hash("手机")));
        when(catalog.pageAfter(eq(0L), anyInt())).thenReturn(List.of(
                product(7, " <b>手机</b><script>hidden</script> ")));

        indexer.sync();

        verify(catalog).pageAfter(eq(7L), anyInt());
        verify(qdrant, never()).upsert(anyMap(), anyMap());
        verify(qdrant, never()).delete(anyList());
    }

    @Test
    void onlyEmbedsNewAndChangedPlainTextAndDeletesAfterLastPage() throws Exception {
        when(qdrant.enabled()).thenReturn(true);
        when(qdrant.fingerprints()).thenReturn(Map.of(1L, hash("手机"), 9L, "old", 42L, "stale"));
        when(catalog.pageAfter(eq(0L), anyInt())).thenReturn(List.of(
                product(1, " 手机 "), product(5, "耳机")));
        when(catalog.pageAfter(eq(5L), anyInt())).thenReturn(List.of(
                new VectorCatalogProduct(9L, "<b>旗舰</b>", "手机", "品牌", "拍照\n  防水", "长续航")));
        when(catalog.pageAfter(eq(9L), anyInt())).thenReturn(List.of());

        indexer.sync();

        String changed = "旗舰 手机 品牌 拍照 防水 长续航";
        InOrder order = inOrder(qdrant, catalog);
        order.verify(qdrant).ensureCollection();
        order.verify(qdrant).fingerprints();
        order.verify(catalog).pageAfter(eq(0L), anyInt());
        order.verify(catalog).pageAfter(eq(5L), anyInt());
        order.verify(catalog).pageAfter(eq(9L), anyInt());
        order.verify(qdrant).upsert(Map.of(5L, "耳机", 9L, changed), Map.of(5L, hash("耳机"), 9L, hash(changed)));
        order.verify(qdrant).delete(List.of(42L));
        verify(qdrant).upsert(anyMap(), anyMap());
        verify(qdrant).delete(anyList());
    }

    @Test
    void boundsTextAndBatchesForBothWritesAndRemovals() {
        when(qdrant.enabled()).thenReturn(true);
        Map<Long, String> stale = LongStream.rangeClosed(100, 200).boxed()
                .collect(Collectors.toMap(id -> id, id -> "stale"));
        when(qdrant.fingerprints()).thenReturn(stale);
        when(catalog.pageAfter(eq(0L), anyInt())).thenReturn(LongStream.rangeClosed(1, 9)
                .mapToObj(id -> product(id, "手机".repeat(300))).toList());

        indexer.sync();

        verify(qdrant).upsert(argThat(texts -> texts.size() == 8
                && texts.values().stream().allMatch(text -> text.length() <= 512 && !text.isBlank())),
                argThat(hashes -> hashes.size() == 8));
        verify(qdrant).upsert(argThat(texts -> texts.size() == 1 && texts.containsKey(9L)),
                argThat(hashes -> hashes.size() == 1 && hashes.containsKey(9L)));
        verify(qdrant).delete(argThat(ids -> ids.size() == 100 && stale.keySet().containsAll(ids)));
        verify(qdrant).delete(argThat(ids -> ids.size() == 1 && stale.containsKey(ids.get(0))));
    }

    @Test
    void failedCatalogScanNeverDeletesEvenAfterSuccessfulBatches() {
        when(qdrant.enabled()).thenReturn(true);
        when(qdrant.fingerprints()).thenReturn(Map.of(42L, "unseen"));
        when(catalog.pageAfter(eq(0L), anyInt())).thenReturn(LongStream.rangeClosed(1, 8)
                .mapToObj(id -> product(id, "手机")).toList());
        when(catalog.pageAfter(eq(8L), anyInt())).thenThrow(new IllegalStateException("database failure"));

        assertDoesNotThrow(indexer::sync);

        verify(qdrant).upsert(anyMap(), anyMap());
        verify(qdrant, never()).delete(anyList());
    }

    @Test
    void failedWriteNeverDeletes() {
        when(qdrant.enabled()).thenReturn(true);
        when(qdrant.fingerprints()).thenReturn(Map.of(42L, "stale"));
        when(catalog.pageAfter(eq(0L), anyInt())).thenReturn(List.of(product(1, "手机")));
        doThrow(new IllegalStateException("embedding failure")).when(qdrant).upsert(anyMap(), anyMap());

        assertDoesNotThrow(indexer::sync);

        verify(qdrant).upsert(anyMap(), anyMap());
        verify(qdrant, never()).delete(anyList());
    }

    private static VectorCatalogProduct product(long id, String name) {
        return new VectorCatalogProduct(id, name, null, null, null, null);
    }

    private static String hash(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
