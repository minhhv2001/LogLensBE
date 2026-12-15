package com.loglens.service.incident;

import com.loglens.oracle.entity.LlErrorLog;

import java.time.Instant;

public interface SpikeAlertService {
    void occurrence(LlErrorLog incident, String project, Instant now);
}
