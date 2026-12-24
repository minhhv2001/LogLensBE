package com.loglens.service.notification;

import com.loglens.helper.NotificationText;
import com.loglens.helper.QueueWorkAvailable;
import org.springframework.context.ApplicationEventPublisher;
import com.loglens.oracle.dao.NotificationDao;
import com.loglens.oracle.entity.LlAiAnalysis;
import com.loglens.oracle.entity.LlAnalysisJob;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.entity.LlNotification;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.loglens.oracle.repository.LlNotificationRepository;
import com.loglens.util.ReminderKey;
import com.loglens.util.SpikeAlertKey;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * One inbox row per Dev and incident, created on receipt; AI completion updates the same row and phone banner.
 */
@Service
@Log4j2
public class IncidentNotificationPublisher {
    private final LlDeveloperRepository developers;
    private final LlNotificationRepository notifications;
    private final NotificationDao dao;
    private final ApplicationEventPublisher events;

    public IncidentNotificationPublisher(LlDeveloperRepository developers, LlNotificationRepository notifications,
            NotificationDao dao, ApplicationEventPublisher events) {
        this.developers = developers;
        this.notifications = notifications;
        this.dao = dao;
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(LlErrorLog error, String project, LlAiAnalysis analysis, Instant now) {
        publish(error, project, analysis, now, analysis == null ? LlAnalysisJob.PENDING : LlAnalysisJob.SUCCEEDED);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(LlErrorLog error, String project, LlAiAnalysis analysis, Instant now, String analysisStatus) {
        String key = "analysis:" + error.getId();
        String title = NotificationText.title(project, error.getEnvironment(),
                analysis == null ? null : analysis.getSeverity(), analysisStatus, error.getIdPreviousLog() != null);
        String author = safe(error.getNameCodeAuthor()).replaceAll("\\s+", " ").trim();
        if (author.codePointCount(0, author.length()) > 80)
            author = author.substring(0, author.offsetByCodePoints(0, 79)) + "…";
        String preview = (author.isEmpty() ? "Chưa xác định Dev" : "Dev: " + author) + " · Nhấn để xem chi tiết";
        int page = 0, created = 0, updated = 0;
        Page<LlDeveloper> recipients;
        do {
            recipients = developers.findByStatusOrderByIdAsc(1, PageRequest.of(page++, 200));
            for (LlDeveloper recipient : recipients) {
                Optional<LlDeveloper> locked = developers.lockById(recipient.getId());
                if (!locked.isPresent() || !Integer.valueOf(1).equals(locked.get().getStatus())) continue;
                List<LlNotification> existing = dao.findByDedupeKey(recipient, key);
                if (!existing.isEmpty()) {
                    LlNotification notice = existing.get(0);
                    boolean finalResult = analysis != null || LlAnalysisJob.DEAD.equals(analysisStatus);
                    if (finalResult && !title.equals(notice.getTitle()) && notice.getReadDate() == null) {
                        // Fence any old in-flight send by changing its title and lease; keep one inbox row.
                        notice.setStatusPush("PENDING");
                        notice.setCountPush(0);
                        notice.setNextPushDate(now);
                        notice.setPushDate(null);
                        notice.setErrorPush(null);
                    }
                    notice.setTitle(title);
                    notice.setContent(preview);
                    notifications.save(notice);
                    updated++;
                    continue;
                }
                LlNotification notice = new LlNotification();
                notice.setIdDeveloper(recipient.getId());
                notice.setIdLog(error.getId());
                notice.setKeyDedupe(key);
                notice.setTitle(title);
                notice.setContent(preview);
                notice.setStatusPush("PENDING");
                notice.setCountPush(0);
                notice.setNextPushDate(now);
                notifications.save(notice);
                created++;
            }
        } while (recipients.hasNext());
        events.publishEvent(new QueueWorkAvailable(QueueWorkAvailable.Queue.PUSH));
        if (analysis == null && LlAnalysisJob.PENDING.equals(analysisStatus))
            events.publishEvent(new QueueWorkAvailable(QueueWorkAvailable.Queue.ANALYSIS));
        log.info("NOTIFICATIONS_PREPARED logId={} analyzed={} created={} updated={}", error.getId(), analysis != null,
                created, updated);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void spike(Long logId, String project, long count, int windowSeconds, Instant now) {
        List<Object[]> metadata = dao.findSpikeMetadata(logId);
        if (metadata.isEmpty()) throw new IllegalStateException("SPIKE_INCIDENT_MISSING");
        Object[] row = metadata.get(0);
        String key = SpikeAlertKey.of(logId, now.toEpochMilli(), count, windowSeconds);
        String title = "Tăng đột biến · " +
                NotificationText.title(project, safe((String) row[0]), (String) row[3], (String) row[4],
                        row[2] != null);
        String period = windowSeconds % 60 == 0 ? windowSeconds / 60 + " phút" : windowSeconds + " giây";
        String author = safe((String) row[1]).replaceAll("\\s+", " ").trim();
        if (author.length() > 80) author = author.substring(0, 79) + "…";
        String content =
                count + " lượt trong " + period + " · " + (author.isEmpty() ? "Chưa xác định Dev" : "Dev: " + author) +
                        " · Nhấn để xem chi tiết";
        int page = 0, created = 0;
        Page<LlDeveloper> recipients;
        do {
            recipients = developers.findByStatusOrderByIdAsc(1, PageRequest.of(page++, 200));
            for (LlDeveloper recipient : recipients) {
                Optional<LlDeveloper> active = developers.lockById(recipient.getId());
                if (!active.isPresent() || !Integer.valueOf(1).equals(active.get().getStatus())) continue;
                if (notifications.existsByIdDeveloperAndKeyDedupe(recipient.getId(), key)) continue;
                LlNotification notice = new LlNotification();
                notice.setIdDeveloper(recipient.getId());
                notice.setIdLog(logId);
                notice.setKeyDedupe(key);
                notice.setTitle(title);
                notice.setContent(content);
                notice.setCreatedDate(now);
                notice.setStatusPush("PENDING");
                notice.setCountPush(0);
                notice.setNextPushDate(now);
                notifications.save(notice);
                created++;
            }
        } while (recipients.hasNext());
        if (created > 0) events.publishEvent(new QueueWorkAvailable(QueueWorkAvailable.Queue.PUSH));
        log.info("SPIKE_NOTIFICATIONS_PREPARED logId={} count={} recipients={}", logId, count, created);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reminder(Long logId, String reason, Instant since, Instant now) {
        List<Object[]> metadata = dao.findReminderMetadata(logId);
        if (metadata.isEmpty()) throw new IllegalStateException("REMINDER_INCIDENT_MISSING");
        Object[] row = metadata.get(0);
        if (!"CRITICAL".equals(row[3])) return;
        String key = ReminderKey.of(logId, now.toEpochMilli(), reason, since.toEpochMilli());
        String title = ("UNCLAIMED".equals(reason) ? "Nhắc nhận xử lý · " : "Nhắc hoàn thành · ") +
                NotificationText.title((String) row[0], (String) row[1], (String) row[3], (String) row[4],
                        row[2] != null);
        long minutes = Math.max(1, (now.getEpochSecond() - since.getEpochSecond()) / 60);
        String age = minutes >= 60 ? minutes / 60 + " giờ " + minutes % 60 + " phút" : minutes + " phút";
        String owner = safe((String) row[5]).replaceAll("\\s+", " ").trim();
        if (owner.length() > 80) owner = owner.substring(0, 79) + "…";
        String content = "UNCLAIMED".equals(reason) ?
                "Lỗi nghiêm trọng chưa ai tiếp nhận sau " + age : "Đang xử lý " + age + " · " +
                (owner.isEmpty() ? "Chưa xác định Dev tiếp nhận" : "Dev tiếp nhận: " + owner);
        content += " · Nhấn để xem chi tiết";
        int page = 0, created = 0;
        Page<LlDeveloper> recipients;
        do {
            recipients = developers.findByStatusOrderByIdAsc(1, PageRequest.of(page++, 200));
            for (LlDeveloper recipient : recipients) {
                Optional<LlDeveloper> active = developers.lockById(recipient.getId());
                if (!active.isPresent() || !Integer.valueOf(1).equals(active.get().getStatus()) ||
                        dao.reminderExists(recipient.getId(), logId)) continue;
                LlNotification notice = new LlNotification();
                notice.setIdDeveloper(recipient.getId());
                notice.setIdLog(logId);
                notice.setKeyDedupe(key);
                notice.setTitle(title);
                notice.setContent(content);
                notice.setCreatedDate(now);
                notice.setStatusPush("PENDING");
                notice.setCountPush(0);
                notice.setNextPushDate(now);
                notifications.save(notice);
                created++;
            }
        } while (recipients.hasNext());
        if (created > 0) events.publishEvent(new QueueWorkAvailable(QueueWorkAvailable.Queue.PUSH));
        log.info("REMINDER_NOTIFICATIONS_PREPARED logId={} reason={} recipients={}", logId, reason, created);
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
