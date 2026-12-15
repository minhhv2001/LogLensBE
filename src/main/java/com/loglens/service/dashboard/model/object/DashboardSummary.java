package com.loglens.service.dashboard.model.object;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Tổng hợp trang chủ; UNKNOWN bao gồm log chưa có chẩn đoán hoặc chưa được phân loại.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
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
    private final long totalOccurrences;
    private final long duplicateEvents;

    public DashboardSummary(long total, long analyzed, long fresh, long processing, long resolved, long critical,
            long high, long medium, long low, long unknown) {
        this(total, analyzed, fresh, processing, resolved, critical, high, medium, low, unknown, total, 0);
    }
}
