package com.loglens.schedule;

import com.loglens.service.incident.IncidentReminderService;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

@Component
@Log4j2
public class IncidentReminderWorker {
    private final IncidentReminderService service;
    private final AtomicBoolean running = new AtomicBoolean();
    @Value("${loglens.reminder.enabled:true}")
    private boolean enabled = true;
    @Value("${loglens.reminder.batch-size:20}")
    private int batchSize = 20;

    public IncidentReminderWorker(IncidentReminderService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${loglens.reminder.poll-delay-ms:60000}")
    public void scan() {
        if (!enabled || !running.compareAndSet(false, true)) return;
        try {
            for (int n = 0; n < Math.max(1, Math.min(100, batchSize)); n++) if (!service.next()) break;
        } catch (RuntimeException failure) {
            log.error("INCIDENT_REMINDER_SCAN_FAILED", failure);
        } finally {
            running.set(false);
        }
    }
}
