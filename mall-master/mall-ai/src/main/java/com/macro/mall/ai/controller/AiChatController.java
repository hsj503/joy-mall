package com.macro.mall.ai.controller;

import com.macro.mall.ai.domain.AiChatMessage;
import com.macro.mall.ai.domain.AiChatRequest;
import com.macro.mall.ai.domain.AiChatResponse;
import com.macro.mall.ai.service.AiChatService;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.constant.AiErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 智能导购与会话接口（设计文档 §3.2）。
 *
 * <p>POST /ai/chat 为全链路演示入口：单独启动 mall-ai(8083) 即可调用，
 * 无需 mall-portal / mall-search 参与（mock-mode 下不发真实 HTTP）。</p>
 */
@RestController
@RequestMapping("/ai")
@Tag(name = "AiChatController", description = "AI智能导购与会话")
public class AiChatController {

    private final AiChatService aiChatService;

    public AiChatController(AiChatService aiChatService) {
        this.aiChatService = aiChatService;
    }

    /**
     * 智能导购入口。参数在这里显式校验并返回双轨错误码 A0004/10004，
     * 不走 @Valid → GlobalExceptionHandler → ResultCode.VALIDATE_FAILED(404) 的接管路径，
     * 保证前端可用 bizCode 精确识别「导购问题不能为空」。
     */
    @Operation(summary = "智能导购对话，返回话术+推荐商品卡+降级标记")
    @PostMapping("/chat")
    public CommonResult<AiChatResponse> chat(@RequestBody(required = false) AiChatRequest request) {
        if (request == null || request.getQuestion() == null || request.getQuestion().trim().isEmpty()) {
            return CommonResult.failed(AiErrorCode.AI_CHAT_QUESTION_EMPTY,
                    "[" + AiErrorCode.AI_CHAT_QUESTION_EMPTY.getBizCode() + "] 导购问题不能为空");
        }
        return CommonResult.success(aiChatService.chat(request));
    }

    @Operation(summary = "新建导购会话")
    @PostMapping("/session/create")
    public CommonResult<Long> createSession(
            @RequestParam(required = false, defaultValue = "0") Long memberId) {
        return CommonResult.success(aiChatService.createSession(memberId));
    }

    @Operation(summary = "查询会话历史消息")
    @GetMapping("/session/{id}/messages")
    public CommonResult<List<AiChatMessage>> messages(@PathVariable("id") Long id) {
        return CommonResult.success(aiChatService.listMessages(id));
    }
}
