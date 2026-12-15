package com.loglens.client.ai;

import com.loglens.client.model.AnalysisResult;
import com.loglens.oracle.entity.LlErrorLog;

public interface LogAnalysisClient {
    boolean isReady();

    AnalysisResult analyze(LlErrorLog log);
}
