package com.macro.mall.ai.enums;

/**
 * AI 降级策略枚举。设计文档 §7.3 的降级链：
 * Dify 异常 → 关键词搜索 → 空结果兜底；T02 先落地空结果兜底，
 * T03 接入 /esProduct/recall 后启用 KEYWORD_SEARCH。
 */
public enum FallbackEnum {
    /** 降级为关键词搜索（T03 接入） */
    KEYWORD_SEARCH("keyword_search"),
    /** 空结果兜底，响应携带 degraded=true */
    EMPTY_RESULT("empty_result"),
    /** 未降级 */
    NONE("none");

    private final String code;

    FallbackEnum(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
