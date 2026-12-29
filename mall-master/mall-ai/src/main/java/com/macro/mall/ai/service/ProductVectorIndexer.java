package com.macro.mall.ai.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.macro.mall.ai.client.QdrantClient;
import com.macro.mall.ai.domain.VectorCatalogProduct;
import com.macro.mall.ai.mapper.VectorCatalogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 按商品 ID 分页读取上架商品，仅为新增或文本变化的商品生成向量。 */
@Service
public class ProductVectorIndexer {
    private static final Logger LOGGER = LoggerFactory.getLogger(ProductVectorIndexer.class);
    private static final int PAGE_SIZE = 128;
    private static final int UPSERT_BATCH = 8;
    private static final int DELETE_BATCH = 100;

    private final QdrantClient qdrant;
    private final VectorCatalogMapper catalog;

    public ProductVectorIndexer(QdrantClient qdrant, VectorCatalogMapper catalog) {
        this.qdrant = qdrant;
        this.catalog = catalog;
    }

    @Scheduled(fixedDelayString = "${ai.vector.sync-interval-ms:60000}", initialDelay = 3000)
    public void sync() {
        try {
            if (qdrant.enabled()) {
                reconcile();
            }
        } catch (Exception e) {
            LOGGER.warn("商品向量同步中断，下轮重试，异常类型={}", e.getClass().getSimpleName());
        }
    }

    private void reconcile() {
        qdrant.ensureCollection();
        Map<Long, String> remaining = new HashMap<>(qdrant.fingerprints());
        Map<Long, String> texts = new HashMap<>();
        Map<Long, String> hashes = new HashMap<>();
        long afterId = 0;
        while (true) {
            List<VectorCatalogProduct> page = catalog.pageAfter(afterId, PAGE_SIZE);
            if (page.isEmpty()) {
                break;
            }
            for (VectorCatalogProduct product : page) {
                if (product.id() <= afterId) {
                    throw new IllegalStateException("商品游标未递增");
                }
                afterId = product.id();
                String previous = remaining.remove(product.id());
                String text = product.indexText();
                if (text.isBlank()) {
                    continue;
                }
                String hash = DigestUtil.sha256Hex(text);
                if (!hash.equals(previous)) {
                    texts.put(product.id(), text);
                    hashes.put(product.id(), hash);
                    if (texts.size() == UPSERT_BATCH) {
                        qdrant.upsert(texts, hashes);
                        texts = new HashMap<>();
                        hashes = new HashMap<>();
                    }
                }
            }
        }
        if (!texts.isEmpty()) {
            qdrant.upsert(texts, hashes);
        }

        // 仅在完整扫描且所有批次写入成功后，清理本服务管理、已不在上架目录中的商品。
        List<Long> stale = new ArrayList<>(remaining.keySet());
        for (int start = 0; start < stale.size(); start += DELETE_BATCH) {
            qdrant.delete(stale.subList(start, Math.min(start + DELETE_BATCH, stale.size())));
        }
    }
}
