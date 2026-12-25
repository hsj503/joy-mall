package com.macro.mall.ai.service.impl;

import com.macro.mall.ai.domain.AiCopyRequest;
import com.macro.mall.ai.domain.AiCopyResponse;
import com.macro.mall.ai.gateway.AiGateway;
import com.macro.mall.ai.service.AiCopyService;
import org.springframework.stereotype.Service;

/**
 * AI 文案服务实现：仅做网关转发，不在业务层裸调 Provider。
 */
@Service
public class AiCopyServiceImpl implements AiCopyService {

    private final AiGateway aiGateway;

    public AiCopyServiceImpl(AiGateway aiGateway) {
        this.aiGateway = aiGateway;
    }

    @Override
    public AiCopyResponse generateCopy(AiCopyRequest request) {
        return aiGateway.generateCopy(request);
    }
}
