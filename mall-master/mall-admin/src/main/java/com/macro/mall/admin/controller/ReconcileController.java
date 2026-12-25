package com.macro.mall.admin.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.admin.domain.ReconcileReport;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.constant.RedisKey;
import com.macro.mall.common.service.RedisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * 后台对账看板接口：读 Redis 共享 key（由 portal 写入）。
 */
@RestController
@RequestMapping("/admin/seckill/reconcile")
@Tag(name = "ReconcileController", description = "对账看板")
public class ReconcileController {

    private final RedisService redisService;
    private final ObjectMapper objectMapper;

    public ReconcileController(RedisService redisService, ObjectMapper objectMapper) {
        this.redisService = redisService;
        this.objectMapper = objectMapper;
    }

    @Operation(summary = "查询对账报告")
    @GetMapping
    public CommonResult<ReconcileReport> report() {
        Object raw = redisService.get(RedisKey.RECONCILE_LAST_KEY);
        if (raw == null) {
            ReconcileReport empty = new ReconcileReport(
                    LocalDateTime.now(), 0, 0, Collections.emptyList());
            return CommonResult.success(empty, "尚未对账");
        }
        try {
            ReconcileReport report = objectMapper.readValue(raw.toString(), ReconcileReport.class);
            return CommonResult.success(report);
        } catch (Exception e) {
            ReconcileReport empty = new ReconcileReport(
                    LocalDateTime.now(), 0, 0, Collections.emptyList());
            return CommonResult.success(empty, "对账数据解析失败");
        }
    }

    @Operation(summary = "手动触发对账（转发到 portal）")
    @PostMapping("/trigger")
    public CommonResult<String> trigger() {
        // 手动触发由 portal 的 Job 自行处理，这里返回提示
        return CommonResult.success("请等待下一次定时对账，或检查 portal 是否运行");
    }
}
