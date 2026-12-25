package com.macro.mall.ai.controller;

import com.macro.mall.ai.domain.AiCopyRequest;
import com.macro.mall.ai.domain.AiCopyResponse;
import com.macro.mall.ai.service.AiCopyService;
import com.macro.mall.common.api.CommonResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.macro.mall.common.constant.AiInternalHeaders;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestHeader;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 文案生成入口，返回可编辑文案与 degraded/source 标记。
 */
@RestController
@RequestMapping("/ai")
@Tag(name = "AiCopyController", description = "AI商品文案生成")
public class AiCopyController {

    private final AiCopyService aiCopyService;

    private final byte[] copyKey;

    public AiCopyController(AiCopyService aiCopyService, @Value("${MALL_AI_COPY_KEY:}") String copyKey) {
        this.copyKey = copyKey.isBlank() ? new byte[0] : copyKey.getBytes(StandardCharsets.UTF_8);
        this.aiCopyService = aiCopyService;
    }

    @Operation(summary = "生成商品文案")
    @PostMapping("/copy")
    public ResponseEntity<CommonResult<AiCopyResponse>> generateCopy(
            @RequestHeader(value = AiInternalHeaders.COPY_KEY, required = false) String supplied,
            @Valid @RequestBody AiCopyRequest request) {
        if (copyKey.length == 0 || supplied == null
                || !MessageDigest.isEqual(copyKey, supplied.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(CommonResult.unauthorized(null));
        }
        return ResponseEntity.ok(CommonResult.success(aiCopyService.generateCopy(request)));
    }
}
