package com.macro.mall.ai.service;

import com.macro.mall.ai.domain.AiCopyRequest;
import com.macro.mall.ai.domain.AiCopyResponse;

/**
 * AI 文案生成服务，业务逻辑由 AiGateway 统一收口。
 */
public interface AiCopyService {

    /**
     * 生成文案，结果允许人工编辑。
     *
     * @param request 文案请求
     * @return 文案响应
     */
    AiCopyResponse generateCopy(AiCopyRequest request);
}
