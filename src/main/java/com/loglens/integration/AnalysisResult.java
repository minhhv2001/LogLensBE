package com.loglens.integration;

import lombok.Getter;

@Getter
public final class AnalysisResult {
    private final String summary, suspectedCause, suggestedFix, evidence, severity, severityReason;
    private final String provider, model;
    private final long durationMs;
    public AnalysisResult(String summary, String suspectedCause, String suggestedFix, String evidence,
            String severity, String severityReason, String provider, String model, long durationMs) {
        this.summary=summary; this.suspectedCause=suspectedCause; this.suggestedFix=suggestedFix;
        this.evidence=evidence; this.severity=severity; this.severityReason=severityReason;
        this.provider=provider; this.model=model; this.durationMs=durationMs;
    }
}
