package com.loglens.integration;

import com.loglens.oracle.entity.LlErrorLog;
public interface LogAnalysisClient {
    boolean isReady();
    AnalysisResult analyze(LlErrorLog log);
}
