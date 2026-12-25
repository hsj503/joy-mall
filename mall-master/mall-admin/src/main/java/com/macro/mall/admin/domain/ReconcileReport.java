package com.macro.mall.admin.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 对账报告（admin 侧，读 Redis 反序列化用）。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ReconcileReport {
    private LocalDateTime checkedAt;
    private int totalActivities;
    private int abnormalCount;
    private List<ReconcileResult> items;
}
