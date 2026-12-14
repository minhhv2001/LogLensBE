package com.loglens.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** Tổng hợp trang chủ; UNKNOWN bao gồm log chưa có chẩn đoán hoặc chưa được phân loại. */
@Getter
@AllArgsConstructor
public class DashboardSummary {
    private final long totalErrors;
    private final long analyzedErrors;
    private final long newErrors;
    private final long inProgressErrors;
    private final long resolvedErrors;
    private final long criticalErrors;
    private final long highErrors;
    private final long mediumErrors;
    private final long lowErrors;
    private final long unclassifiedErrors;
}
