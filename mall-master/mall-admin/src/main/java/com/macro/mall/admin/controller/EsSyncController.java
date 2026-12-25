package com.macro.mall.admin.controller;

import com.macro.mall.admin.service.EsSyncProducer;
import com.macro.mall.common.api.CommonResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * ES 异步同步手动触发接口（演示用）。
 */
@RestController
@RequestMapping("/admin/es/sync")
@Tag(name = "EsSyncController", description = "ES 同步")
public class EsSyncController {

    private final EsSyncProducer esSyncProducer;

    public EsSyncController(EsSyncProducer esSyncProducer) {
        this.esSyncProducer = esSyncProducer;
    }

    @Operation(summary = "手动触发商品 ES 同步")
    @PostMapping("/product/{id}")
    public CommonResult<String> syncProduct(@PathVariable Long id,
                                           @RequestParam(defaultValue = "upsert") String action) {
        if (!"upsert".equalsIgnoreCase(action) && !"delete".equalsIgnoreCase(action)) {
            return CommonResult.failed("action 必须为 upsert 或 delete");
        }
        esSyncProducer.sendSync(id, action.toUpperCase());
        return CommonResult.success("同步消息已投递");
    }
}
