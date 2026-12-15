package com.loglens.service.analysis.model.object;

import com.loglens.oracle.entity.LlErrorLog;

public final class AnalysisClaim {
    public final Long jobId;
    public final String token;
    public final LlErrorLog log;
    public final boolean resultExists;

    public AnalysisClaim(Long jobId, String token, LlErrorLog log, boolean resultExists) {
        this.jobId = jobId;
        this.token = token;
        this.log = log;
        this.resultExists = resultExists;
    }
}
