package com.loglens.service.incident.impl;

import com.loglens.oracle.dao.SpikeAlertDao;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.service.incident.SpikeAlertService;
import com.loglens.service.notification.IncidentNotificationPublisher;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Runs in the ingest transaction after a unique event receipt was inserted. Project locking serializes instances.
 */
@Service("spikeAlertService")
@Log4j2
public class SpikeAlertServiceImpl implements SpikeAlertService {
    private final SpikeAlertDao dao;
    private final IncidentNotificationPublisher publisher;
    @Value("${loglens.spike.threshold:100}")
    private long configuredThreshold = 100;
    @Value("${loglens.spike.window-seconds:300}")
    private int configuredWindow = 300;
    @Value("${loglens.spike.cooldown-seconds:300}")
    private int configuredCooldown = 300;

    public SpikeAlertServiceImpl(SpikeAlertDao dao, IncidentNotificationPublisher publisher) {
        this.dao = dao;
        this.publisher = publisher;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void occurrence(LlErrorLog incident, String project, Instant now) {
        long threshold = Math.max(2, configuredThreshold);
        int window = Math.max(1, Math.min(86400, configuredWindow)), cooldown = Math.max(window, configuredCooldown);
        if (incident.getOccurrenceCount() < threshold || incident.getSpikeAlertDate() != null &&
                incident.getSpikeAlertDate().isAfter(now.minusSeconds(cooldown))) return;
        Long count = dao.countOccurrences(incident, now, window);
        if (count < threshold) return;
        int claimed = dao.claimAlert(incident, now, cooldown);
        if (claimed != 1) return;
        incident.setSpikeAlertDate(now);
        publisher.spike(incident.getId(), project, count, window, now);
        log.warn("ERROR_SPIKE logId={} uniqueEvents={} windowSeconds={} cooldownSeconds={}", incident.getId(), count,
                window, cooldown);
    }
}
