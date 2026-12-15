package com.loglens.service.statistics.model.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

@JsonInclude(JsonInclude.Include.ALWAYS)
@Getter
@AllArgsConstructor
public final class StatisticsResponse {
    private final int year;
    private final String timeZone;

    private final String projectOrder;
    private final long from;

    private final long toExclusive;

    private final long generatedAt;

    private final long totalErrors;

    private final long errorTypeCount;

    private final long affectedProjects;
    private final List<Monthly> monthly;
    private final List<ErrorType> byType;
    private final List<ProjectRank> byProject;
    private final List<FrequentError> frequentErrors;

    @JsonInclude(JsonInclude.Include.ALWAYS)
    @Getter
    @AllArgsConstructor
    public static final class Monthly {
        private final int month;
        private final String label;
        private final long count;
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    @Getter
    @AllArgsConstructor
    public static final class ErrorType {
        private final String exceptionType;
        private final long count;
        private final boolean other;
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    @Getter
    @AllArgsConstructor
    public static final class ProjectRank {
        private final String project;
        private final Long projectId;
        private final long count;
        private final boolean other;
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    @Getter
    @AllArgsConstructor
    public static final class FrequentError {
        private final String incidentId, project, environment, exceptionType, className, methodName, fileName;
        private final Long lineNumber;
        private final long count, lastOccurredAt;
    }
}
