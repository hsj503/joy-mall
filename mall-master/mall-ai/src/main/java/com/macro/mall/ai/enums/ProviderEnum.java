package com.macro.mall.ai.enums;

/**
 * AI Provider 枚举，code 用于 ai_call_log.provider 与 /ai/health 返回。
 * MOCK 仅用于 mock-mode 标记；LOCAL 用于降级结果提供者。
 */
public enum ProviderEnum {
    DEEPSEEK("deepseek", "https://api.deepseek.com"),
    OPENAI("openai", "https://api.openai.com/v1"),
    OPENAI_COMPATIBLE("openai-compatible", ""),
    ANTHROPIC("anthropic", "https://api.anthropic.com/v1"),
    GEMINI("gemini", "https://generativelanguage.googleapis.com/v1beta/openai"),
    QWEN("qwen", "https://dashscope.aliyuncs.com/compatible-mode/v1"),
    GLM("glm", "https://open.bigmodel.cn/api/paas/v4"),
    MOONSHOT("moonshot", "https://api.moonshot.cn/v1"),
    DOUBAO("doubao", "https://ark.cn-beijing.volces.com/api/v3"),
    SILICONFLOW("siliconflow", "https://api.siliconflow.cn/v1"),
    DIFY("dify"),
    FASTGPT("fastgpt"),
    VECTOR("vector"),
    LOCAL("local"),
    MOCK("mock");

    private final String code;
    private final String defaultBaseUrl;

    ProviderEnum(String code) {
        this(code, null);
    }

    ProviderEnum(String code, String defaultBaseUrl) {
        this.code = code;
        this.defaultBaseUrl = defaultBaseUrl;
    }

    public boolean isDirectModel() {
        return defaultBaseUrl != null;
    }

    public String getDefaultBaseUrl() {
        return defaultBaseUrl;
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
