package com.loglens.service;

import lombok.extern.log4j.Log4j2;


import com.loglens.oracle.entity.*;
import com.loglens.oracle.repository.*;

import java.time.Instant;
import java.util.Optional;
import javax.persistence.*;

import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/**
 * One inbox row per Dev and incident, created on receipt, enriched after AI without another push.
 */
@Service
@Log4j2
public class IncidentNotificationPublisher {
    private final LlDeveloperRepository developers;
    private final LlNotificationRepository notifications;
    private final EntityManager em;

    public IncidentNotificationPublisher(LlDeveloperRepository developers, LlNotificationRepository notifications, EntityManager em) {
        this.developers = developers;
        this.notifications = notifications;
        this.em = em;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(LlErrorLog error, String project, LlAiAnalysis analysis, Instant now) {
        String key = "analysis:" + error.getId();
        String title = "[" + project + " · " + error.getEnvironment() + "] " + (analysis == null ? "Đã nhận lỗi" : "Đã phân tích lỗi");
        String preview = analysis == null ? "Chưa có phân tích AI. " + safe(error.getTypeRootException() == null ? error.getTypeException() : error.getTypeRootException()) + ": " + safe(error.getMessageException()) : analysis.getSummary();
        if (preview.length() > 1000) preview = preview.substring(0, 1000) + "…";
        int page = 0, created = 0, updated = 0;
        Page<LlDeveloper> recipients;
        do {
            recipients = developers.findByStatusOrderByIdAsc(1, PageRequest.of(page++, 200));
            for (LlDeveloper recipient : recipients) {
                Optional<LlDeveloper> locked = developers.lockById(recipient.getId());
                if (!locked.isPresent() || !Integer.valueOf(1).equals(locked.get().getStatus())) continue;
                java.util.List<LlNotification> existing = em.createQuery("select n from LlNotification n where n.idDeveloper=:developer and n.keyDedupe=:key", LlNotification.class)
                        .setParameter("developer", recipient.getId()).setParameter("key", key).setMaxResults(1).getResultList();
                if (!existing.isEmpty()) {
                    LlNotification notice = existing.get(0);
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
        log.info("NOTIFICATIONS_PREPARED logId={} analyzed={} created={} updated={}", error.getId(), analysis != null, created, updated);
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
