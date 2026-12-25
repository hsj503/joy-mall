package com.macro.mall.ai.controller;

import com.macro.mall.ai.config.AiProperties;
import com.macro.mall.ai.enums.ProviderEnum;
import com.macro.mall.ai.gateway.AiGateway;
import com.macro.mall.common.api.CommonResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI Provider 连通状态接口。
 * mock-mode=true 时所有状态返回 "MOCK" 标记，便于无 Key 环境验证网关链路。
 */
@RestController
@RequestMapping("/ai")
@Tag(name = "AiHealthController", description = "AI Provider健康检查")
public class AiHealthController {

    private final AiGateway aiGateway;
    private final AiProperties properties;

    public AiHealthController(AiGateway aiGateway, AiProperties properties) {
        this.aiGateway = aiGateway;
        this.properties = properties;
    }

    @Operation(summary = "Provider连通状态")
    @GetMapping("/health")
    public CommonResult<Map<String, Object>> health() {
        Map<String, Object> statuses = new LinkedHashMap<>();
        boolean mockMode = properties.getProvider().isMockMode();
        if (mockMode) {
            statuses.put(ProviderEnum.MOCK.getCode(), "MOCK");
        }
        statuses.put(ProviderEnum.DIFY.getCode(),
                mockMode ? "MOCK" : aiGateway.health(ProviderEnum.DIFY));
        statuses.put(ProviderEnum.FASTGPT.getCode(),
                mockMode ? "MOCK" : aiGateway.health(ProviderEnum.FASTGPT));
        return CommonResult.success(statuses);
    }
}
