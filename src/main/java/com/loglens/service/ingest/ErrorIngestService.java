package com.loglens.service.ingest;

import com.loglens.service.ingest.model.request.ErrorIngestRequest;
import com.loglens.service.ingest.model.response.ErrorIngestResponse;

public interface ErrorIngestService {
    ErrorIngestResponse accept(ErrorIngestRequest request);
}
