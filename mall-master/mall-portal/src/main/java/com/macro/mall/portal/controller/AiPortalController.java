package com.macro.mall.portal.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.macro.mall.common.api.CommonResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;

/**
 * C 端智能导购聚合入口（设计文档 §3.2 /portal/ai/chat）。
 *
 * <p>mall-ai(8083) 与 mall-portal 是独立进程，这里用 RestTemplate 轻量转发，
 * 地址由 {@code ai.service.base-url} 配置。转发失败时返回明确的降级响应
 * （degraded=true + 友好提示），绝不把 500 堆栈抛给前端；
 * 单独启动 mall-ai 时也可直接调 /ai/chat 完成全链路演示。</p>
 */
@RestController
@RequestMapping("/portal/ai")
@Tag(name = "AiPortalController", description = "C端AI智能导购聚合")
public class AiPortalController {

    private static final Logger LOGGER = LoggerFactory.getLogger(AiPortalController.class);
    private static final String DEGRADED_SOURCE = "portal_forward_fallback";

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${ai.service.base-url:http://localhost:8083}")
    private String aiBaseUrl;

    @Value("${ai.service.chat-path:/ai/chat}")
    private String chatPath;

    public AiPortalController(@Qualifier("aiForwardRestTemplate") RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    /**
     * 转发智能导购请求到 mall-ai。
     *
     * @param body 同 /ai/chat 入参（sessionId/memberId/question/topN）
     * @return 同 /ai/chat 出参；失败时返回降级 payload
     */
    @Operation(summary = "C端智能导购对话(转发mall-ai，失败自动降级)")
    @PostMapping("/chat")
    public CommonResult<JsonNode> chat(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = body == null ? new HashMap<>() : new HashMap<>(body);
        if (payload.get("question") == null) {
            payload.put("question", "");
        }
        if (payload.get("topN") == null) {
            payload.put("topN", 3);
        }

        String url = aiBaseUrl + chatPath;
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.POST, new HttpEntity<>(payload, headers), String.class);
            String responseBody = response.getBody();
            if (responseBody == null || responseBody.trim().isEmpty()) {
                LOGGER.warn("mall-ai返回空响应，触发C端降级 url={}", url);
                return CommonResult.success(degradedPayload("AI服务返回空响应"));
            }
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode data = root.path("data");
            if (data.isMissingNode() || data.isNull()) {
                LOGGER.warn("mall-ai响应缺少data字段，触发C端降级 url={}", url);
                return CommonResult.success(degradedPayload("AI服务返回数据异常"));
            }
            return CommonResult.success(data);
        } catch (Exception e) {
            LOGGER.warn("转发mall-ai失败，返回明确降级响应 url={} error={}", url, e.toString());
            return CommonResult.success(degradedPayload("AI服务暂时不可用，已降级"));
        }
    }

    /** 构造与 /ai/chat 同构的降级 payload，前端无需分支即可渲染 */
    private JsonNode degradedPayload(String reason) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("sessionId", 0L);
        node.put("answer", reason + "，请稍后重试，或直接访问 mall-ai(8083) 的 /ai/chat 体验完整链路。");
        // items 保持为空数组，前端商品卡区域自然显示空态
        node.putArray("items");
        node.put("source", DEGRADED_SOURCE);
        node.put("degraded", true);
        node.put("provider", "local");
        node.put("requestId", "");
        return node;
    }
}
