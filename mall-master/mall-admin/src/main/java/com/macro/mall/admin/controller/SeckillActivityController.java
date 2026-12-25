package com.macro.mall.admin.controller;

import com.macro.mall.admin.domain.SeckillActivity;
import com.macro.mall.admin.service.SeckillActivityService;
import com.macro.mall.common.api.CommonResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 后台秒杀活动管理接口。
 */
@RestController
@RequestMapping("/admin/seckill/activity")
@Tag(name = "SeckillActivityController", description = "秒杀活动管理")
public class SeckillActivityController {

    private final SeckillActivityService activityService;

    public SeckillActivityController(SeckillActivityService activityService) {
        this.activityService = activityService;
    }

    @Operation(summary = "创建活动")
    @PostMapping
    public CommonResult<Long> create(@RequestBody SeckillActivity activity) {
        return CommonResult.success(activityService.create(activity));
    }

    @Operation(summary = "编辑活动")
    @PutMapping
    public CommonResult<Integer> update(@RequestBody SeckillActivity activity) {
        return CommonResult.success(activityService.update(activity));
    }

    @Operation(summary = "活动列表")
    @GetMapping("/list")
    public CommonResult<List<SeckillActivity>> list() {
        return CommonResult.success(activityService.list());
    }

    @Operation(summary = "活动详情")
    @GetMapping("/{id}")
    public CommonResult<SeckillActivity> get(@PathVariable Long id) {
        return CommonResult.success(activityService.get(id));
    }

    @Operation(summary = "上架并预热库存")
    @PostMapping("/{id}/online")
    public CommonResult<Boolean> online(@PathVariable Long id) {
        return CommonResult.success(activityService.online(id));
    }
}
