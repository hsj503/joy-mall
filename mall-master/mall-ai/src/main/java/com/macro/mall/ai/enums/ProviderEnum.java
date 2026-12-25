package com.macro.mall.ai.enums;

/**
 * AI Provider 枚举，code 用于 ai_call_log.provider 与 /ai/health 返回。
 * MOCK 仅用于 mock-mode 标记；LOCAL 用于降级结果提供者。
 */
public enum ProviderEnum {
    DIFY("dify"),
    FASTGPT("fastgpt"),
    VECTOR("vector"),
    LOCAL("local"),
    MOCK("mock");

    private final String code;

    ProviderEnum(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    /**
     * 按 code 查找枚举，找不到时返回 null。
     */
    public static ProviderEnum fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (ProviderEnum provider : values()) {
            if (provider.code.equalsIgnoreCase(code.trim())) {
                return provider;
            }
        }
        return null;
    }
}
