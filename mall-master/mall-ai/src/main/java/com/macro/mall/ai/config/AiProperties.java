package com.macro.mall.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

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
 * 用户提供真实 Key 后把 mock-mode 改为 false 并填入 api-key/app-id 即可，无需改代码。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai")
public class AiProperties {

    /** Provider 全局开关 */
    private Provider provider = new Provider();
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
