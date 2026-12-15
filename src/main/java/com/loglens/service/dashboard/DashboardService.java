package com.loglens.service.dashboard;

import com.loglens.service.dashboard.model.response.DashboardResponse;

public interface DashboardService {
    DashboardResponse get(String project, String environment, Long from, Long to);
}
