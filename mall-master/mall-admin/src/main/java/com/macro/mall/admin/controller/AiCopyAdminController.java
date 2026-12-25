package com.macro.mall.admin.controller;

import com.macro.mall.common.api.CommonResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.macro.mall.common.constant.AiInternalHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * 后台 AI 文案生成入口：转发到 mall-ai /ai/copy。
 * 避免 JWT secret 不一致 + CORS 坑。
 */
@RestController
@RequestMapping("/admin/ai/copy")
@Tag(name = "AiCopyAdminController", description = "AI 文案")
public class AiCopyAdminController {

    private final RestTemplate aiForwardRestTemplate;

    @Value("${ai.copy.base-url:http://localhost:8083}")
    private String aiBaseUrl;

    @Value("${MALL_AI_COPY_KEY:}")
    private String copyKey;

    public AiCopyAdminController(@Qualifier("aiForwardRestTemplate") RestTemplate aiForwardRestTemplate) {
        this.aiForwardRestTemplate = aiForwardRestTemplate;
    }

    @Operation(summary = "AI 文案生成（转发 mall-ai）")
    @PostMapping
    public CommonResult<Map<String, Object>> copy(@RequestBody Map<String, Object> request) {
        if (copyKey.isBlank()) {
            return degraded();
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(AiInternalHeaders.COPY_KEY, copyKey);
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

            ResponseEntity<Map> response = aiForwardRestTemplate.postForEntity(
                    aiBaseUrl + "/ai/copy", entity, Map.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                @SuppressWarnings("unchecked")
                Map<String, Object> body = response.getBody();
                // 检查响应体 code 字段，mall-ai 可能返回 HTTP 200 + body code 401
                Object codeObj = body.get("code");
                if (codeObj instanceof Number && ((Number) codeObj).longValue() == 200L) {
                    // mall-ai 返回的是 CommonResult 包装，需解包内层 data，
                    // 否则前端 res.data 拿到 {code,message,data} 而非文案 payload。
                    Object nested = body.get("data");
                    if (nested instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> payload = (Map<String, Object>) nested;
                        if (payload.containsKey("text")) {
                            return CommonResult.success(payload);
                        }
                    }
                }
            }
        } catch (org.springframework.web.client.RestClientException e) {
            // 服务不可用、认证失败或超时：返回相同的单层降级结构。
        }
        return degraded();
    }

    private CommonResult<Map<String, Object>> degraded() {
        return CommonResult.success(Map.of("text", "[MOCK] AI 文案生成不可用", "provider", "local",
                "degraded", true, "source", "empty_result", "editable", true));
    }
}
