package com.macro.mall.portal.controller;

import com.macro.mall.common.annotation.RateLimit;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.portal.domain.SeckillActivity;
import com.macro.mall.portal.domain.SeckillResult;
import com.macro.mall.portal.service.SeckillService;
import com.macro.mall.portal.service.UmsMemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * C 端秒杀接口：下单、结果轮询、活动列表。
 */
@RestController
@RequestMapping("/portal/seckill")
@Tag(name = "SeckillController", description = "秒杀下单与查询")
public class SeckillController {

    private final SeckillService seckillService;
    private final UmsMemberService memberService;

    public SeckillController(SeckillService seckillService, UmsMemberService memberService) {
        this.seckillService = seckillService;
        this.memberService = memberService;
    }

    @Operation(summary = "秒杀下单，返回排队中")
    @PostMapping("/order")
    @RateLimit(key = "seckill", limit = 100, window = 60)
    public CommonResult<Long> order(@RequestParam Long activityId) {
        Long memberId = memberService.getCurrentMember().getId();
        return CommonResult.success(seckillService.seckill(activityId, memberId), "排队中");
    }

    @Operation(summary = "轮询秒杀下单结果")
    @GetMapping("/result")
    public CommonResult<SeckillResult> result(@RequestParam Long activityId) {
        Long memberId = memberService.getCurrentMember().getId();
        return CommonResult.success(seckillService.queryResult(activityId, memberId));
    }

    @Operation(summary = "秒杀活动列表")
    @GetMapping("/activity/list")
    public CommonResult<List<SeckillActivity>> activityList() {
        return CommonResult.success(seckillService.listActivities());
    }
}
