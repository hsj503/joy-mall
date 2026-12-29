package com.macro.mall.ai.config;

import com.macro.mall.ai.enums.ProviderEnum;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Set;

/**
 * AI 线配置绑定，前缀为 ai。
 *
 * <p>配置示例（application-dev.yml）：
 * <pre>
 * ai:
 *   provider:
 *     mock-mode: true
 *   dify:
 *     base-url: http://localhost:8000/v1
 *     api-key: ""
 *     app-id: ""
 * </pre>
 * mock-mode=true 时所有 Provider 客户端返回结构化假数据，仍走网关/降级/日志链路；
 * 非模拟模式通过 ai.model.provider 选择原有 Dify 或直连模型。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai")
public class AiProperties {

    /** Provider 全局开关 */
    private Provider provider = new Provider();
    private Model model = new Model();
    private Vector vector = new Vector();

    @PostConstruct
    void checkModel() {
        if (!provider.isMockMode() && vector.isEnabled()) {
            vector.validate();
        }
        if (!provider.isMockMode() && model.getProvider() != ProviderEnum.DIFY) {
            model.validate();
        }
    }

    /** 本机 BGE-M3 和 Qdrant。单独限制为回环端口，不复用生成模型的密钥及代理。 */
    @Data
    public static class Vector {
        private boolean enabled;
        private int embeddingPort = 18084;
        private int qdrantPort = 6333;
        private String collection = "joymall_products_bge_m3_v1";
        private int timeoutMs = 1500;
        private double minScore = 0.42;
        private long syncIntervalMs = 60000;

        private void validate() {
            if (embeddingPort < 1 || embeddingPort > 65535 || qdrantPort < 1 || qdrantPort > 65535
                    || collection == null || !collection.matches("joymall_[a-z0-9_]{1,64}")
                    || timeoutMs < 1 || timeoutMs > 5000 || syncIntervalMs < 5000
                    || !Double.isFinite(minScore) || minScore < 0 || minScore > 1) {
                throw new IllegalArgumentException("请检查 ai.vector 的本机端口、集合名、分数和超时配置");
            }
        }
    }

    /** 密钥只在服务端读取。不要生成包含字段的 toString。 */
    @Getter
    @Setter
    public static class Model {
        private ProviderEnum provider = ProviderEnum.DIFY;
        private String baseUrl = "";
        private String apiKey = "";
        private String name = "";
        private int maxTokens = 384;

        public String getBaseUrl() {
            String base = baseUrl == null || baseUrl.isBlank() ? provider.getDefaultBaseUrl() : baseUrl.trim();
            return base == null ? "" : base.replaceFirst("/+$", "");
        }

        public String getName() {
            if (name != null && !name.isBlank()) return name.trim();
            return provider == ProviderEnum.DEEPSEEK ? "deepseek-flash" : "";
        }

        public void validate() {
            if (provider == null || !provider.isDirectModel()) {
                throw new IllegalArgumentException("请选择受支持的 ai.model.provider");
            }
            if (getName().isEmpty() || maxTokens < 1 || maxTokens > 4096) {
                throw new IllegalArgumentException("需要模型名，输出 token 上限应在 1 到 4096 之间");
            }
            URI uri;
            try {
                uri = URI.create(getBaseUrl());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("无效的模型地址");
            }
            boolean local = uri.getHost() != null &&
                    Set.of("127.0.0.1", "localhost", "[::1]").contains(uri.getHost());
            if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
                    || uri.getFragment() != null || uri.getPort() > 65535 || uri.getPort() == 0
                    || !("https".equals(uri.getScheme()) || local && "http".equals(uri.getScheme()))) {
                throw new IllegalArgumentException("模型地址须为 HTTPS 或回环地址，且不能包含凭据、查询或片段");
            }
            if (apiKey == null || apiKey.isBlank()) {
                if (!(local && provider == ProviderEnum.OPENAI_COMPATIBLE)) {
                    throw new IllegalArgumentException("请在服务端配置模型密钥 MALL_AI_MODEL_KEY");
                }
            } else if (apiKey.chars().anyMatch(c -> c < 33 || c > 126)) {
                throw new IllegalArgumentException("模型密钥包含不支持的字符");
            }
        }
    }

    /** Dify 工作流/知识库配置 */
    private Dify dify = new Dify();
    /** FastGPT 知识库配置 */
    private FastGpt fastgpt = new FastGpt();
    /** 超时配置，网关硬上限 8s 见设计文档 §7.3 */
    private Timeout timeout = new Timeout();
    /** 限流阈值；T02 的 @RateLimit 注解使用默认值，此处供 T03 编程式限流复用 */
    private RateLimit rateLimit = new RateLimit();
    /** mall-search 内部关键词召回接口配置（T03 混合检索使用） */
    private Search search = new Search();

    @Data
    public static class Provider {
        /** 是否使用结构化 mock 数据（默认开启，避免缺 Key 阻塞开发） */
        private boolean mockMode = true;
    }

    @Data
    public static class Dify {
        private String baseUrl = "http://localhost:8000/v1";
        /** 由用户提供，禁止硬编码 */
        @ToString.Exclude
        private String apiKey = "";
        /** 由用户提供，禁止硬编码 */
        private String appId = "";
        /** 向量召回使用的 Dify 知识库 ID，由用户提供 */
        private String datasetId = "";
        /** 单次 HTTP 调用超时 */
        private int timeoutMs = 8000;
    }

    @Data
    public static class FastGpt {
        private String baseUrl = "http://localhost:3000/api";
        /** 由用户提供，禁止硬编码 */
        @ToString.Exclude
        private String apiKey = "";
        /** 由用户提供，禁止硬编码 */
        private String appId = "";
        private int timeoutMs = 8000;
    }

    @Data
    public static class Timeout {
        /** AiGateway 统一超时闸门，硬规则 8000ms */
        private int gatewayMs = 8000;
        /** TCP 连接超时 */
        private int connectMs = 2000;
    }

    @Data
    public static class RateLimit {
        private int limit = 10;
        private int window = 60;
    }

    /**
     * mall-search 关键词召回接口配置。
     * mock-mode=true 时 KeywordRecallClient 不会发起该 HTTP 调用，
     * 而直接走 DB 兜底与演示商品池，保证单独启动 mall-ai 可演示。
     */
    @Data
    public static class Search {
        /** mall-search 服务地址 */
        private String baseUrl = "http://localhost:8081";
        /** 内部关键词召回路径 */
        private String recallPath = "/esProduct/recall";
        /** 单次 HTTP 调用超时（毫秒），小于网关 8s 上限 */
        private int timeoutMs = 3000;
    }
}
