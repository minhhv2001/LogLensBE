package com.loglens.service.notification.impl;

import com.loglens.client.model.ProcessingFailure;
import com.loglens.config.application.ProcessingProperties;
import com.loglens.oracle.dao.NotificationDao;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.entity.LlNotification;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.loglens.oracle.repository.LlNotificationRepository;
import com.loglens.service.notification.model.object.PushDelivery;
import com.loglens.service.notification.NotificationDeliveryService;
import com.loglens.util.ProcessingTime;
import com.loglens.util.ReminderKey;
import com.loglens.util.SpikeAlertKey;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionDefinition;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Attempt and next-push timestamp provide a lease/fence using existing columns.
 */
@Service("notificationDeliveryService")
@Log4j2
public class NotificationDeliveryServiceImpl implements NotificationDeliveryService {

    private final LlNotificationRepository notifications;
    private final LlDeveloperRepository developers;
    private final ProcessingProperties properties;
    private final TransactionTemplate tx;
    private final NotificationDao dao;

    public NotificationDeliveryServiceImpl(LlNotificationRepository notifications, LlDeveloperRepository developers,
            ProcessingProperties properties, PlatformTransactionManager manager, NotificationDao dao) {
        this.dao = dao;
        this.notifications = notifications;
        this.developers = developers;
        this.properties = properties;
        tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public Optional<PushDelivery> claimNext() {
        return tx.execute(status -> {
            Instant now = ProcessingTime.now();
            for (LlNotification candidate : notifications.findPushClaimable(now, PageRequest.of(0, 10))) {
                if (candidate.getCountPush() >= properties.getPush().getMaxAttempts()) {
                    if (notifications.retireExhaustedPush(candidate.getId(), now,
                            properties.getPush().getMaxAttempts()) == 1)
                        log.warn("PUSH_EXHAUSTED notificationId={} logId={} attempts={}", candidate.getId(),
                                candidate.getIdLog(), candidate.getCountPush());
                    continue;
                }
                Instant expires = now.plusSeconds(properties.getPush().getLeaseSeconds());
                if (notifications.claimPush(candidate.getId(), now, expires, properties.getPush().getMaxAttempts()) !=
                        1)
                    continue;
                LlNotification notification = notifications.findById(candidate.getId())
                        .orElseThrow(() -> new IllegalStateException("CLAIMED_NOTIFICATION_MISSING"));
                Optional<LlDeveloper> developer = developers.findById(notification.getIdDeveloper());
                String token = developer.isPresent() ? developer.get().getFcmToken() : null;
                boolean eligible = developer.isPresent() && Integer.valueOf(1).equals(developer.get().getStatus()) &&
                        token != null && !token.trim().isEmpty();
                return Optional.of(
                        new PushDelivery(notification.getId(), notification.getIdLog(), notification.getCountPush(),
                                expires, token, eligible, notification.getIdDeveloper(), notification.getTitle()));
            }
            return Optional.empty();
        });
    }

    @Override
    public Map<String, String> preview(PushDelivery delivery) {
        return tx.execute(status -> {
            Map<String, String> display = new LinkedHashMap<>();
            List<Object[]> rows = dao.findDeliveryPreview(delivery);
            if (!rows.isEmpty()) {
                Object[] row = rows.get(0);
                if (delivery.title != null && !delivery.title.equals(row[5]))
                    throw new ProcessingFailure("PUSH_SUPERSEDED", 0, true);
                display.put("project", compact(row[0], 50));
                display.put("environment", compact(row[1], 20));
                display.put("codeAuthor", compact(row[2], 80));
                display.put("severity", row[3] == null ? "UNKNOWN" : String.valueOf(row[3]));
                display.put("analysisStatus", row[4] == null ? "PENDING" : String.valueOf(row[4]));
                if (row[6] != null) display.put("previousIncidentId", String.valueOf(row[6]));
                ReminderKey.Info reminder = ReminderKey.parse((String) row[7]);
                if (reminder != null) {
                    if (row[12] != null) throw new ProcessingFailure("REMINDER_ALREADY_READ", 0, true);
                    if (dao.hasNewerReminder(delivery.id, reminder))
                        throw new ProcessingFailure("REMINDER_SUPERSEDED", 0, true);
                    int phase = ((Number) row[8]).intValue();
                    Instant since = (Instant) row[9];
                    boolean unclaimed = "UNCLAIMED".equals(reminder.reason);
                    if (phase != (unclaimed ? 1 : 2) || since == null || since.toEpochMilli() != reminder.since ||
                            unclaimed && (row[11] != null || !"CRITICAL".equals(row[3])))
                        throw new ProcessingFailure("REMINDER_NO_LONGER_DUE", 0, true);
                    display.put("notificationType", "REMINDER");
                    display.put("reminderReason", reminder.reason);
                    display.put("reminderAt", String.valueOf(reminder.at));
                    display.put("reminderSince", String.valueOf(reminder.since));
                    display.put("assignedDeveloper", compact(row[10], 80));
                }
                SpikeAlertKey.Info spike = SpikeAlertKey.parse((String) row[7]);
                if (spike != null) {
                    display.put("notificationType", "SPIKE");
                    display.put("spikeCount", String.valueOf(spike.count));
                    display.put("spikeWindowSeconds", String.valueOf(spike.windowSeconds));
                    display.put("spikeAt", String.valueOf(spike.at));
                }
            }
            return display;
        });
    }

    private static String compact(Object value, int max) {
        String text = value == null ? "" : String.valueOf(value).replaceAll("\\s+", " ").trim();
        int count = text.codePointCount(0, text.length());
        return count <= max ? text : text.substring(0, text.offsetByCodePoints(0, max - 1)) + "…";
    }

    @Override
    public boolean sent(PushDelivery delivery) {
        return finish(delivery, "SENT", ProcessingTime.now(), null, 0);
    }

    @Override
    public boolean skipped(PushDelivery delivery) {
        return finish(delivery, "SKIPPED", null, "DEVICE_OR_ACCOUNT_NOT_AVAILABLE", 0);
    }

    @Override
    public boolean failed(PushDelivery delivery, ProcessingFailure error) {
        if ("FCM_DEVICE_UNREGISTERED".equals(error.getMessage()) ||
                "REMINDER_ALREADY_READ".equals(error.getMessage()) ||
                "REMINDER_SUPERSEDED".equals(error.getMessage()) ||
                "REMINDER_NO_LONGER_DUE".equals(error.getMessage()))
            return finish(delivery, "SKIPPED", null, error.getMessage(), 0);
        boolean dead = error.isPermanent() || delivery.attempt >= properties.getPush().getMaxAttempts();
        long delay = Math.min(3600L, (long) properties.getPush().getRetryDelaySeconds() *
                (1L << Math.min(10, Math.max(0, delivery.attempt - 1))));
        return finish(delivery, dead ? "FAILED" : "PENDING", null, error.getMessage(),
                Math.max(delay, error.getRetryAfterSeconds()));
    }

    private boolean finish(PushDelivery delivery, String state, Instant sent, String error, long delay) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            Instant now = ProcessingTime.now();
            if (delivery.title != null)
                return notifications.finishPush(delivery.id, delivery.attempt, delivery.lease, state,
                        now.plusSeconds(delay), sent, error, now, delivery.title) == 1;
            return notifications.finishPush(delivery.id, delivery.attempt, delivery.lease, state,
                    now.plusSeconds(delay), sent, error, now) == 1;
        }));
    }
}
