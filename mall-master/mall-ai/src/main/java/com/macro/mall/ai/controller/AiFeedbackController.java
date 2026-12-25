package com.macro.mall.ai.controller;

import com.macro.mall.ai.domain.AiFeedbackRequest;
import com.macro.mall.ai.service.AiFeedbackService;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.constant.AiErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 检索反馈写入接口（设计文档 §3.2 / Phase 4）。
 * 前端商品卡「查看/加购/购买」事件回写 ai_search_feedback。
 */
@RestController
@RequestMapping("/ai")
@Tag(name = "AiFeedbackController", description = "检索反馈写入")
public class AiFeedbackController {

    private final AiFeedbackService aiFeedbackService;

    public AiFeedbackController(AiFeedbackService aiFeedbackService) {
        this.aiFeedbackService = aiFeedbackService;
    }

    /**
     * 参数非法返回 A0005/10005，只有真正的写入异常才返回 A0006/10006。
     * 显式校验避免 @Valid → ResultCode.VALIDATE_FAILED(404) 接管双轨错误码。
     */
    @Operation(summary = "写入一条检索反馈")
    @PostMapping("/feedback")
    public CommonResult<Boolean> feedback(@RequestBody(required = false) AiFeedbackRequest request) {
        String invalidReason = aiFeedbackService.validate(request);
        if (invalidReason != null) {
            return CommonResult.failed(AiErrorCode.AI_FEEDBACK_INVALID,
                    "[" + AiErrorCode.AI_FEEDBACK_INVALID.getBizCode() + "] " + invalidReason);
        }
        boolean saved = aiFeedbackService.record(request);
        // bizCode(A0006) 供前端精确识别，code(10006L) 供 CommonResult 传输
        return saved ? CommonResult.success(true)
                : CommonResult.failed(AiErrorCode.AI_FEEDBACK_FAILED,
                        "[" + AiErrorCode.AI_FEEDBACK_FAILED.getBizCode() + "] 反馈写入失败，请稍后重试");
    }
}
