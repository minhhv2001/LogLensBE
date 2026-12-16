package com.loglens.schedule;

import com.loglens.service.incident.IncidentReminderService;
import com.loglens.helper.AdaptivePoll;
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
    private final AdaptivePoll poll = new AdaptivePoll();
    @Value("${loglens.reminder.enabled:true}")
    private boolean enabled = true;
    @Value("${loglens.reminder.batch-size:20}")
    private int batchSize = 20;

    public IncidentReminderWorker(IncidentReminderService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${loglens.reminder.poll-delay-ms:300000}")
    public void scan() {
        if (!enabled || !poll.ready() || !running.compareAndSet(false, true)) return;
        try {
            int count = 0;
            for (int n = 0; n < Math.max(1, Math.min(100, batchSize)); n++) {
                if (!service.next()) break;
                count++;
            }
            log.info("QUEUE_SCAN REMINDER count={}", count);
            poll.busy();
        } catch (RuntimeException failure) {
            long delay = poll.failed();
            if (poll.logFailure()) log.error("INCIDENT_REMINDER_SCAN_FAILED retrySeconds={}", delay, failure);
        } finally {
            running.set(false);
        }
    }
}
