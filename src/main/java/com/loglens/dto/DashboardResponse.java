package com.loglens.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
@Getter
@AllArgsConstructor
public final class DashboardResponse {
    private final DashboardSummary summary;
    private final List<TimeBucket> trend;
    private final List<ProjectBucket> byProject;
    private final List<PriorityError> priority;
    private final long from, to, generatedAt;
    private final String timeZone, bucketUnit;
    private final Long priorityTotal;

    public DashboardResponse(DashboardSummary summary,List<TimeBucket> trend,List<ProjectBucket> byProject,List<PriorityError> priority,long from,long to,long generatedAt,String timeZone,String bucketUnit){
        this(summary,trend,byProject,priority,from,to,generatedAt,timeZone,bucketUnit,null);
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    @Getter
    @AllArgsConstructor
    public static final class TimeBucket {
        private final String label;
        private final long count;
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    @Getter
    @AllArgsConstructor
    public static final class ProjectBucket {
        private final String project;
        private final long count;
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    @Getter
    @AllArgsConstructor
    public static final class PriorityError {
        private final String id, project, environment, summary, severity, status;
        private final long occurredAt;
        private final String assignedDeveloper, className, methodName, fileName;
        private final Long lineNumber;
    }
}
