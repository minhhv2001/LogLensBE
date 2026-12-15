package com.loglens.client.model;

import lombok.Getter;

@Getter
public final class AnalysisResult {
    private final String summary;

    private final String suspectedCause;

    private final String suggestedFix;

    private final String evidence;

    private final String severity;

    private final String severityReason;
    private final String provider;

    private final String model;
    private final long durationMs;

    public AnalysisResult(String summary, String suspectedCause, String suggestedFix, String evidence,
            String severity, String severityReason, String provider, String model, long durationMs) {
        this.summary = summary;
        this.suspectedCause = suspectedCause;
        this.suggestedFix = suggestedFix;
        this.evidence = evidence;
        this.severity = severity;
        this.severityReason = severityReason;
        this.provider = provider;
        this.model = model;
        this.durationMs = durationMs;
    }
}
