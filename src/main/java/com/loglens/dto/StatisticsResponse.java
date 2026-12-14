package com.loglens.dto;

import java.util.List;
import lombok.*;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.ALWAYS) @Getter @AllArgsConstructor
public final class StatisticsResponse {
    private final int year;
    private final String timeZone,projectOrder;
    private final long from,toExclusive,generatedAt,totalErrors,errorTypeCount,affectedProjects;
    private final List<Monthly> monthly;
    private final List<ErrorType> byType;
    private final List<ProjectRank> byProject;
    private final List<FrequentError> frequentErrors;
    @JsonInclude(JsonInclude.Include.ALWAYS) @Getter @AllArgsConstructor
    public static final class Monthly { private final int month;private final String label;private final long count; }
    @JsonInclude(JsonInclude.Include.ALWAYS) @Getter @AllArgsConstructor
    public static final class ErrorType { private final String exceptionType;private final long count;private final boolean other; }
    @JsonInclude(JsonInclude.Include.ALWAYS) @Getter @AllArgsConstructor
    public static final class ProjectRank { private final String project;private final Long projectId;private final long count;private final boolean other; }
    @JsonInclude(JsonInclude.Include.ALWAYS) @Getter @AllArgsConstructor
    public static final class FrequentError {
        private final String incidentId,project,environment,exceptionType,className,methodName,fileName;
        private final Long lineNumber;
        private final long count,lastOccurredAt;
    }
}
