package com.macro.mall.ai.client;

import com.macro.mall.ai.domain.RecallItem;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * mock-mode / ES 与 DB 均无数据时的演示商品池。
 *
 * <p>仅用于保证「单独启动 mall-ai 也能完整演示」：不编造任何真实凭证、
 * 不发真实 HTTP，结果带 [MOCK] 说明且 skuId 为固定演示 ID。
 * 顺序按 keyword 哈希做确定性轮转，使不同问题得到不同的可复现结果。</p>
 */
public final class DemoProductCatalog {

    private static final List<RecallItem> CATALOG = buildCatalog();

    private DemoProductCatalog() {
    }

    /**
     * 返回按关键词确定性轮转的演示候选。
     *
     * @param keyword 检索关键词，可为空
     * @param limit   条数上限
     * @return 新的候选列表（深拷贝，调用方可安全修改）
     */
    public static List<RecallItem> mockHits(String keyword, int limit) {
        int size = Math.max(1, Math.min(limit, CATALOG.size()));
        int shift = Math.floorMod(keyword == null ? 0 : keyword.hashCode(), CATALOG.size());
        List<RecallItem> result = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            result.add(copy(CATALOG.get((shift + i) % CATALOG.size())));
        }
        return result;
    }

    /**
     * 返回完整演示商品池的深拷贝。
     *
     * @return 演示候选列表
     */
    public static List<RecallItem> all() {
        List<RecallItem> result = new ArrayList<>(CATALOG.size());
        for (RecallItem item : CATALOG) {
            result.add(copy(item));
        }
        return result;
    }

    private static RecallItem copy(RecallItem source) {
        return RecallItem.builder()
                .skuId(source.getSkuId())
                .name(source.getName())
                .price(source.getPrice())
                .pic(source.getPic())
                .sale(source.getSale())
                .stock(source.getStock())
                .subTitle(source.getSubTitle())
                .build();
    }

    private static List<RecallItem> buildCatalog() {
        List<RecallItem> items = new ArrayList<>();
        items.add(item(1001L, "[MOCK] 红米 Note 拍照手机", "999.00", 860, 120));
        items.add(item(1002L, "[MOCK] realme 影像手机", "1299.00", 720, 88));
        items.add(item(1003L, "[MOCK] 荣耀 X 系列拍照手机", "1599.00", 530, 45));
        items.add(item(1004L, "[MOCK] vivo Y 系列人像手机", "1899.00", 610, 60));
        items.add(item(1005L, "[MOCK] 小米 13 徕卡影像手机", "1999.00", 480, 150));
        items.add(item(1006L, "[MOCK] OPPO Find X6 影像旗舰", "3999.00", 990, 30));
        items.add(item(1007L, "[MOCK] vivo X90 蔡司影像手机", "2999.00", 350, 26));
        items.add(item(1008L, "[MOCK] iPhone 15 影像旗舰", "4999.00", 400, 70));
        return Collections.unmodifiableList(items);
    }

    private static RecallItem item(Long skuId, String name, String price, Integer sale, Integer stock) {
        return RecallItem.builder()
                .skuId(skuId)
                .name(name)
                .price(new BigDecimal(price))
                .pic("")
                .sale(sale)
                .stock(stock)
                .subTitle("AI 导购演示商品 · [MOCK]")
                .build();
    }
}
