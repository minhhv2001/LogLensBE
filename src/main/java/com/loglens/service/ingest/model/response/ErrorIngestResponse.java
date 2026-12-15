package com.loglens.service.ingest.model.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.loglens.oracle.entity.LlAnalysisJob;
import com.loglens.oracle.entity.LlErrorLog;
import lombok.Getter;

import java.time.Instant;

@Getter
@JsonInclude(JsonInclude.Include.ALWAYS)
public final class ErrorIngestResponse {
    private final Long previousIncidentId;
    private final Long logId;
    private final String eventId;

    private final String project;

    private final String environment;
    private final Instant occurredAt;

    private final Instant receivedAt;
    private final Integer status;
    private final Long analysisJobId;
    private final String analysisStatus;
    private final boolean duplicate;

    private final boolean aggregated;
    private final long occurrences;

    public ErrorIngestResponse(LlErrorLog log, LlAnalysisJob job, String project, boolean duplicate) {
        this(log, job, project, duplicate, false, log.getCodeEvent(), log.getOccurredDate(), log.getReceivedDate());
    }

    public ErrorIngestResponse(LlErrorLog log, LlAnalysisJob job, String project, boolean duplicate, boolean aggregated,
            String eventId, Instant occurred, Instant received) {
        this.previousIncidentId = log.getIdPreviousLog();
        this.logId = log.getId();
        this.eventId = eventId;
        this.project = project;
        this.environment = log.getEnvironment();
        this.occurredAt = occurred;
        this.receivedAt = received;
        this.status = log.getStatus();
        this.analysisJobId = job.getId();
        this.analysisStatus = job.getStatus();
        this.duplicate = duplicate;
        this.aggregated = aggregated;
        this.occurrences = log.getOccurrenceCount() == null ? 1 : log.getOccurrenceCount();
    }
}
