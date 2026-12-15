package com.loglens.service.analysis;

import com.loglens.client.model.AnalysisResult;
import com.loglens.client.model.ProcessingFailure;
import com.loglens.service.analysis.model.object.AnalysisClaim;

import java.util.Optional;

public interface AnalysisQueueService {

    Optional<AnalysisClaim> claimNext();

    boolean complete(AnalysisClaim claim, AnalysisResult result);

    boolean fail(AnalysisClaim claim, ProcessingFailure failure);
}
