package com.macro.mall.ai.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.ai.client.DifyClient;
import com.macro.mall.ai.client.FastGPTClient;
import com.macro.mall.ai.client.VectorStoreClient;
import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.domain.AiCallLog;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.domain.AiCopyRequest;
import com.macro.mall.ai.domain.AiCopyResponse;
import com.macro.mall.ai.enums.FallbackEnum;
import com.macro.mall.ai.enums.ProviderEnum;
import com.macro.mall.ai.service.AiCallLogService;
import com.macro.mall.common.annotation.RateLimit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * AI 统一网关：所有 Provider 调用必须经此收口。
 *
 * <p>职责：用户级限流（复用 T01 @RateLimit）、8s 超时闸门、异常降级为
 * degraded=true 的空结果（T03 接入关键词搜索后替换）、每次调用写 ai_call_log。
 * 任何 Provider 异常都不向调用方抛出，绝不把 AI 问题传播到交易链路（§7.3）。</p>
 */
@Service
public class AiGateway {

    private static final Logger LOGGER = LoggerFactory.getLogger(AiGateway.class);
    private static final String COPY_API_PATH = "/workflows/run";
    private static final String CHAT_API_PATH = "/chat-messages";
    private static final int MAX_ERROR_MSG_LENGTH = 500;
    /** mock-mode 下可文档化的 Provider 降级探针：问题含此串时模拟 Provider 返回空文本 */
    private static final String MOCK_PROVIDER_DOWN_PROBE = "__provider_down__";
    /** 模拟 Provider 返回合法 JSON 但 answer 为空，交给 T02 既有 extractText 判空 */
    private static final String MOCK_EMPTY_PROVIDER_RESPONSE = "{\"data\":{\"outputs\":{\"answer\":\"\"}}}";

    private final DifyClient difyClient;
    private final FastGPTClient fastGPTClient;
    private final VectorStoreClient vectorStoreClient;
    private final AiCallLogService aiCallLogService;
    private final AiProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AiGateway(DifyClient difyClient, FastGPTClient fastGPTClient,
                     VectorStoreClient vectorStoreClient, AiCallLogService aiCallLogService,
                     AiProperties properties) {
        this.difyClient = difyClient;
        this.fastGPTClient = fastGPTClient;
        this.vectorStoreClient = vectorStoreClient;
        this.aiCallLogService = aiCallLogService;
        this.properties = properties;
    }

    /**
     * 生成商品文案：mock-mode 下走同一条链路，只是数据由客户端伪造并带 [MOCK] 标记。
     *
     * @param request 文案请求
     * @return 文案响应，失败时 degraded=true 且不抛异常
     */
    @RateLimit(key = "ai", limit = 10, window = 60)
    public AiCopyResponse generateCopy(AiCopyRequest request) {
        long start = System.currentTimeMillis();
        ProviderEnum attemptedProvider = properties.getProvider().isMockMode()
                ? ProviderEnum.MOCK : ProviderEnum.DIFY;

        if (request == null) {
            return fallback("请求参数为空", attemptedProvider, start);
        }

        try {
            String query = buildQuery(request);
            Map<String, Object> variables = new HashMap<>();
            variables.put("skuId", request.getSkuId());
            variables.put("type", request.getType());

            String raw = Mono.fromCallable(() -> difyClient.workflow(query, variables))
                    .subscribeOn(Schedulers.boundedElastic())
                    .timeout(Duration.ofMillis(properties.getTimeout().getGatewayMs()))
                    .block();
            String text = extractText(raw);
            if (text == null || text.trim().isEmpty()) {
                return fallback("AI返回内容为空", attemptedProvider, start);
            }

            AiCallLog log = buildLog(attemptedProvider, true, false, null);
            asyncLog(log, start);
            AiCopyResponse response = new AiCopyResponse();
            response.setText(text.trim());
            response.setProvider(attemptedProvider.getCode());
            response.setDegraded(false);
            response.setSource("provider");
            response.setEditable(true);
            return response;
        } catch (Exception e) {
            LOGGER.warn("AI文案生成失败，触发降级 provider={}", attemptedProvider.getCode(), e);
            return fallback(e.getClass().getSimpleName() + ": " + e.getMessage(), attemptedProvider, start);
        }
    }

    /**
     * 生成智能导购话术（T03 接入，复用 T02 的限流 / 8s 超时 / 降级 / 日志链路）。
     *
     * <p>本方法只负责「话术」与降级标记；推荐商品卡片由 {@code AiChatServiceImpl}
     * 调用 HybridSearchService 填充。任何 Provider 异常都在此收口，
     * 返回 degraded=true 的降级响应，绝不抛到业务层（§7.3）。</p>
     *
     * @param request 导购请求
     * @return 含 answer/degraded/source 的响应，items 由业务层填充
     */
    @RateLimit(key = "ai", limit = 10, window = 60)
    public AiChatResponse chat(AiChatRequest request) {
        long start = System.currentTimeMillis();
        ProviderEnum attemptedProvider = properties.getProvider().isMockMode()
                ? ProviderEnum.MOCK : ProviderEnum.DIFY;

        if (request == null || request.getQuestion() == null || request.getQuestion().trim().isEmpty()) {
            return chatFallback("请求参数为空", attemptedProvider, start);
        }

        try {
            String user = request.getMemberId() == null ? "mall-guest" : String.valueOf(request.getMemberId());
            String raw = Mono.fromCallable(() -> difyClient.chatMessages(request.getQuestion(), user))
                    .subscribeOn(Schedulers.boundedElastic())
                    .timeout(Duration.ofMillis(properties.getTimeout().getGatewayMs()))
                    .block();
            // mock-mode 演示探针：无需改配置、无需真实凭证，即可走完
            // 「Provider 返回空文本 → extractText 判空 → chatFallback → ai_call_log(fallback=1)」
            // 这条 T02 已有的降级链路，供 demo-script 分镜 6 演示 provider 侧降级。
            if (properties.getProvider().isMockMode()
                    && request.getQuestion().contains(MOCK_PROVIDER_DOWN_PROBE)) {
                raw = MOCK_EMPTY_PROVIDER_RESPONSE;
            }
            String text = extractText(raw);
            if (text == null || text.trim().isEmpty()) {
                return chatFallback("AI返回内容为空", attemptedProvider, start);
            }

            AiCallLog log = buildChatLog(attemptedProvider, true, false, null);
            asyncLog(log, start);

            AiChatResponse response = new AiChatResponse();
            response.setAnswer(decorateAnswer(request.getQuestion(), text, attemptedProvider));
            response.setDegraded(false);
            response.setSource("provider");
            response.setProvider(attemptedProvider.getCode());
            response.setGatewaySource("provider");
            response.setItems(new ArrayList<>());
            return response;
        } catch (Exception e) {
            LOGGER.warn("AI导购话术生成失败，触发降级 provider={}", attemptedProvider.getCode(), e);
            return chatFallback(e.getClass().getSimpleName() + ": " + e.getMessage(), attemptedProvider, start);
        }
    }

    /** 构造导购降级响应并写失败日志，业务层据此切换为关键词+语义混合检索 */
    private AiChatResponse chatFallback(String errorMsg, ProviderEnum attemptedProvider, long start) {
        AiCallLog log = buildChatLog(attemptedProvider, false, true, errorMsg);
        asyncLog(log, start);
        AiChatResponse response = new AiChatResponse();
        response.setAnswer("AI 导购服务暂时不可用，已为您切换为关键词 + 语义混合检索结果，可直接查看下方商品。");
        response.setDegraded(true);
        response.setSource(FallbackEnum.KEYWORD_SEARCH.getCode());
        response.setProvider(ProviderEnum.LOCAL.getCode());
        response.setGatewaySource(FallbackEnum.KEYWORD_SEARCH.getCode());
        response.setItems(new ArrayList<>());
        return response;
    }

    private AiCallLog buildChatLog(ProviderEnum provider, boolean success, boolean fallback, String errorMsg) {
        return AiCallLog.builder()
                .module("chat")
                .provider(provider.getCode())
                .apiPath(CHAT_API_PATH)
                .tokens(0)
                .success(success)
                .fallback(fallback)
                .errorMsg(errorMsg == null ? null : errorMsg.substring(0,
                        Math.min(errorMsg.length(), MAX_ERROR_MSG_LENGTH)))
                .build();
    }

    /**
     * mock-mode 下把 Provider 的占位文本包装成可读的导购话术；
     * 真实模式直接返回 Provider 文本。
     */
    private String decorateAnswer(String question, String text, ProviderEnum provider) {
        if (provider == ProviderEnum.MOCK) {
            return "[MOCK 智能导购] 根据您的问题「" + question.trim()
                    + "」，结合关键词与语义两路召回为您筛选了以下商品，点击卡片可查看详情。";
        }
        return text.trim();
    }

    /**
     * Provider 连通状态，供 /ai/health 使用。
     *
     * @param provider Provider 枚举
     * @return 是否可用；mock-mode 下均为 true
     */
    public boolean health(ProviderEnum provider) {
        if (properties.getProvider().isMockMode()) {
            return true;
        }
        if (provider == null) {
            return false;
        }
        switch (provider) {
            case DIFY:
                return difyClient.health();
            case FASTGPT:
                return fastGPTClient.health();
            case VECTOR:
                return !vectorStoreClient.search("health", 1).isEmpty();
            default:
                return false;
        }
    }

    /** 构造降级响应并记录失败日志，绝不抛出异常 */
    private AiCopyResponse fallback(String errorMsg, ProviderEnum attemptedProvider, long start) {
        AiCallLog log = buildLog(attemptedProvider, false, true, errorMsg);
        asyncLog(log, start);
        AiCopyResponse response = new AiCopyResponse();
        // T02 先返回空结果占位；T03 接入 /esProduct/recall 后改为关键词搜索结果
        response.setText("");
        response.setProvider(ProviderEnum.LOCAL.getCode());
        response.setDegraded(true);
        response.setSource(FallbackEnum.EMPTY_RESULT.getCode());
        response.setEditable(true);
        return response;
    }

    /** 日志写入失败不能影响业务响应 */
    private void asyncLog(AiCallLog log, long start) {
        log.setCostMs((int) Math.max(0L, System.currentTimeMillis() - start));
        try {
            aiCallLogService.asyncLog(log);
        } catch (Exception e) {
            LOGGER.warn("AI调用日志投递异常，忽略", e);
        }
    }

    private AiCallLog buildLog(ProviderEnum provider, boolean success, boolean fallback, String errorMsg) {
        return AiCallLog.builder()
                .module("copy")
                .provider(provider.getCode())
                .apiPath(COPY_API_PATH)
                .tokens(0)
                .success(success)
                .fallback(fallback)
                .errorMsg(errorMsg == null ? null : errorMsg.substring(0,
                        Math.min(errorMsg.length(), MAX_ERROR_MSG_LENGTH)))
                .build();
    }

    private static String buildQuery(AiCopyRequest request) {
        StringBuilder builder = new StringBuilder("请为SKU ")
                .append(request.getSkuId())
                .append(" 生成")
                .append(request.getType())
                .append("文案");
        if (request.getExtra() != null && !request.getExtra().trim().isEmpty()) {
            builder.append("，要求：").append(request.getExtra().trim());
        }
        return builder.toString();
    }

    /**
     * 从 Provider 响应中提取有效文案。
     *
     * <p>严格区分两种情况：原始响应不是 JSON（纯文本正文）时才回退 raw；
     * JSON 合法但所有候选字段都为空/空白，或只有 error 字段时返回 null，
     * 由 generateCopy 走 degraded=true 降级，绝不把错误 JSON 当文案（§7.2 A0002 / §7.3）。</p>
     */
    private String extractText(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(raw);
        } catch (Exception e) {
            // 原始响应本身是纯文本（非 JSON），按正文处理
            LOGGER.debug("AI返回非JSON文本，按纯文本正文处理", e);
            return raw;
        }
        if (root == null || root.isNull()) {
            return null;
        }
        // JSON 字符串字面量等价于纯文本正文
        if (root.isTextual()) {
            return root.asText().trim().isEmpty() ? null : root.asText();
        }

        String[] paths = {"data.outputs.answer", "data.outputs.text", "data.answer", "answer", "text"};
        for (String path : paths) {
            JsonNode node = root;
            for (String segment : path.split("\\.")) {
                node = node == null ? null : node.get(segment);
            }
            if (node != null && node.isTextual() && !node.asText().trim().isEmpty()) {
                return node.asText();
            }
        }
        // 合法 JSON 但没有有效文案：包括 {"answer":""}、{"answer":"   "}、
        // {"error":"rate limited"} 等错误/空响应，统一降级
        LOGGER.warn("AI返回合法JSON但无有效文案，触发降级 hasErrorField={}", root.has("error"));
        return null;
    }
}
