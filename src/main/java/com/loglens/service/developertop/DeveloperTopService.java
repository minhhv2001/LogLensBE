package com.loglens.service.developertop;

import com.loglens.service.developertop.model.response.DeveloperTopResponse;

public interface DeveloperTopService {
    DeveloperTopResponse get(Integer selectedYear, Integer month, String fromDate, String toDate, String selectedMetric,
            String project, String environment, int limit);
}
