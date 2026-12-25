package com.macro.mall.ai.service;

import com.macro.mall.ai.domain.HybridItem;
import com.macro.mall.ai.domain.HybridSearchResult;

import java.util.List;

/**
 * 混合检索服务：ES 关键词召回 + 向量召回 → RRF 融合排序。
 *
 * <p>任一路失败/为空时单路降级并在 source 标注，绝不抛异常中断导购链路（§7.3）。</p>
 */
public interface HybridSearchService {

    /**
     * 设计文档 §3.2 定义的方法签名：返回 RRF 融合后的有序命中列表。
     *
     * @param keyword 检索关键词
     * @param topN    返回条数
     * @param rrfK    RRF 参数 k（默认 60）
     * @return 融合后的命中列表
     */
    List<HybridItem> hybridSearch(String keyword, int topN, int rrfK);

    /**
     * 带元信息的混合检索，供 Controller 与导购编排使用。
     *
     * @param keyword 检索关键词
     * @param topN    返回条数
     * @param rrfK    RRF 参数 k
     * @return 含 source/degraded/requestId 的完整结果
     */
    HybridSearchResult search(String keyword, int topN, int rrfK);
}
