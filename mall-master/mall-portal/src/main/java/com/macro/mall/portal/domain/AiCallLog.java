package com.macro.mall.portal.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * ai_call_log 表实体（mall-portal 侧，两线共用，按 module 区分）。
 * created_at 由数据库默认值生成，插入语句不显式写入。
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiCallLog {
    private Long id;
    /** chat/copy/search/reconcile/seckill */
    private String module;
    private String provider;
    private String apiPath;
    private Integer costMs;
    private Integer tokens;
    private Boolean success;
    /** 是否触发降级 */
    private Boolean fallback;
    private String errorMsg;
}
