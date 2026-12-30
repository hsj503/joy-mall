package com.macro.mall.ai.controller;

import com.macro.mall.ai.domain.HelpCitation;
import com.macro.mall.ai.service.HelpCenter;
import com.macro.mall.common.api.CommonResult;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class HelpController {
    private final HelpCenter help;

    public HelpController(HelpCenter help) {
        this.help = help;
    }

    @Operation(summary = "查看公开帮助文章与导购引用原文")
    @GetMapping("/ai/help/articles")
    public CommonResult<List<HelpCitation>> articles() {
        return CommonResult.success(help.articles());
    }
}
