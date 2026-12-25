package com.macro.mall.ai.controller;

import com.macro.mall.ai.domain.HybridSearchRequest;
import com.macro.mall.ai.domain.HybridSearchResult;
import com.macro.mall.ai.service.HybridSearchService;
import com.macro.mall.common.api.CommonResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 混合检索接口（设计文档 §3.2 / Phase 4）。
 * 结果带 source（both/es/vector/keyword_search/empty_result）与 degraded 标记。
 */
@RestController
@RequestMapping("/search")
@Tag(name = "AiSearchController", description = "ES+向量混合检索")
public class AiSearchController {

    private final HybridSearchService hybridSearchService;

    public AiSearchController(HybridSearchService hybridSearchService) {
        this.hybridSearchService = hybridSearchService;
    }

    @Operation(summary = "混合检索 GET：关键词+向量 RRF 融合")
    @GetMapping("/hybrid")
    public CommonResult<HybridSearchResult> hybridByGet(
            @RequestParam(required = false, defaultValue = "") String keyword,
            @RequestParam(required = false, defaultValue = "20") Integer topN,
            @RequestParam(required = false, defaultValue = "60") Integer rrfK) {
        if (isBlank(keyword)) {
            return CommonResult.validateFailed("keyword不能为空");
        }
        return CommonResult.success(hybridSearchService.search(keyword, orDefault(topN, 20), orDefault(rrfK, 60)));
    }

    @Operation(summary = "混合检索 POST：JSON 入参")
    @PostMapping("/hybrid")
    public CommonResult<HybridSearchResult> hybridByPost(
            @RequestBody(required = false) HybridSearchRequest request) {
        if (request == null || isBlank(request.getKeyword())) {
            return CommonResult.validateFailed("keyword不能为空");
        }
        return CommonResult.success(hybridSearchService.search(
                request.getKeyword(), orDefault(request.getTopN(), 20), orDefault(request.getRrfK(), 60)));
    }

    /** GET 与 POST 统一空 keyword 行为，避免一端 200 返回兜底、另一端 404 */
    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static int orDefault(Integer value, int defaultValue) {
        return value == null || value <= 0 ? defaultValue : value;
    }
}
