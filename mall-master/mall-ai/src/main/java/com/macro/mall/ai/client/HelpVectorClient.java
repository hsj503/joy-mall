package com.macro.mall.ai.client;

import cn.hutool.crypto.digest.DigestUtil;
import com.macro.mall.ai.client.VectorStoreClient.VectorHit;
import com.macro.mall.ai.config.AiProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 帮助中心 FAQ 的独立向量索引。仅商品客户端以 QdrantClient 类型注入 Spring。 */
@Component
public class HelpVectorClient {
    private final QdrantClient qdrant;

    public HelpVectorClient(@Qualifier("aiWebClient") WebClient web, AiProperties properties) {
        this.qdrant = new QdrantClient(web, properties, QdrantClient.Corpus.HELP);
    }

    public boolean enabled() {
        return qdrant.enabled();
    }

    /** 仅接收完整快照。空快照不触发清理，失败交由调用方降级或重试。 */
    public synchronized void sync(Map<Long, String> texts) {
        if (!enabled() || texts == null) return;
        Map<Long, String> snapshot = new LinkedHashMap<>(texts);
        if (snapshot.isEmpty()) return;
        snapshot.forEach((id, text) -> {
            if (id == null || id <= 0 || text == null || text.isBlank()) {
                throw new IllegalArgumentException("FAQ 编号和索引文本无效");
            }
        });

        qdrant.ensureCollection();
        Map<Long, String> remaining = qdrant.fingerprints();
        Map<Long, String> changed = new LinkedHashMap<>();
        Map<Long, String> hashes = new LinkedHashMap<>();
        for (Map.Entry<Long, String> entry : snapshot.entrySet()) {
            Long id = entry.getKey();
            String hash = DigestUtil.sha256Hex(entry.getValue());
            if (hash.equals(remaining.remove(id))) continue;
            changed.put(id, entry.getValue());
            hashes.put(id, hash);
            if (changed.size() == QdrantClient.UPSERT_BATCH) {
                qdrant.upsert(changed, hashes);
                changed.clear();
                hashes.clear();
            }
        }
        if (!changed.isEmpty()) qdrant.upsert(changed, hashes);

        // 所有写入都确认完成后，才按归属和 ID 清理快照中已不存在的点。
        List<Long> stale = List.copyOf(remaining.keySet());
        for (int start = 0; start < stale.size(); start += QdrantClient.DELETE_BATCH) {
            qdrant.delete(stale.subList(start, Math.min(start + QdrantClient.DELETE_BATCH, stale.size())));
        }
    }

    public List<VectorHit> search(String query, int topN) {
        return qdrant.search(query, topN);
    }
}
