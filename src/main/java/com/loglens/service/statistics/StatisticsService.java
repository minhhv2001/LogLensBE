package com.loglens.service.statistics;

import com.loglens.service.statistics.model.response.StatisticsResponse;

public interface StatisticsService {
    StatisticsResponse get(Integer selectedYear, String project, String environment, String exceptionType,
            String projectOrder);
}
