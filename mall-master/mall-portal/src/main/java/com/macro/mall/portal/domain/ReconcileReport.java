package com.macro.mall.portal.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 对账报告：汇总所有活动的对账结果。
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
