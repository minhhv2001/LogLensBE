package com.loglens.service.incident.impl;

import com.loglens.oracle.dao.IncidentReminderDao;
import com.loglens.service.incident.IncidentReminderService;
import com.loglens.service.notification.IncidentNotificationPublisher;
import com.loglens.util.ProcessingTime;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionDefinition;

import java.time.Instant;
import java.util.List;

/**
 * Claims one overdue stage and publishes in the same transaction; safe across backend instances.
 */
@Service("incidentReminderService")
@Log4j2
public class IncidentReminderServiceImpl implements IncidentReminderService {
    private final IncidentReminderDao dao;
    private final IncidentNotificationPublisher publisher;
    private final TransactionTemplate tx;
    @Value("${loglens.reminder.unclaimed-seconds:900}")
    private long unclaimedSeconds = 900;
    @Value("${loglens.reminder.processing-seconds:14400}")
    private long processingSeconds = 14400;
    @Value("${loglens.reminder.repeat-seconds:3600}")
    private long repeatSeconds = 3600;

    public IncidentReminderServiceImpl(IncidentReminderDao dao, IncidentNotificationPublisher publisher,
            PlatformTransactionManager manager) {
        this.dao = dao;
        this.publisher = publisher;
        tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public boolean next() {
        return Boolean.TRUE.equals(tx.execute(status -> {
            Instant now = ProcessingTime.now(), unclaimed = now.minusSeconds(
                    Math.max(60, unclaimedSeconds)), processing = now.minusSeconds(
                    Math.max(60, processingSeconds)), repeat = now.minusSeconds(Math.max(60, repeatSeconds));
            List<Object[]> candidates = dao.findDue(repeat, unclaimed, processing);
            if (candidates.isEmpty()) return false;
            Object[] candidate = candidates.get(0);
            Long id = (Long) candidate[0];
            int phase = ((Number) candidate[1]).intValue();
            Instant since = (Instant) candidate[2];
            int claimed = dao.claim(now, id, phase, repeat, unclaimed, processing);
            if (claimed == 1) {
                String reason = phase == 1 ? "UNCLAIMED" : "IN_PROGRESS";
                publisher.reminder(id, reason, since, now);
                log.warn("INCIDENT_REMINDER logId={} reason={} ageSeconds={}", id, reason,
                        Math.max(0, now.getEpochSecond() - since.getEpochSecond()));
            }
            return true;
        }));
    }
}
