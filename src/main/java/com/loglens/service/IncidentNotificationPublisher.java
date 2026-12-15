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
 * One inbox row per Dev and incident, created on receipt; AI completion updates the same row and phone banner.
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
        publish(error,project,analysis,now,analysis==null?LlAnalysisJob.PENDING:LlAnalysisJob.SUCCEEDED);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(LlErrorLog error,String project,LlAiAnalysis analysis,Instant now,String analysisStatus) {
        String key = "analysis:" + error.getId();
        String title = NotificationText.title(project,error.getEnvironment(),analysis==null?null:analysis.getSeverity(),analysisStatus);
        String author = safe(error.getNameCodeAuthor()).replaceAll("\\s+", " ").trim();
        if(author.codePointCount(0,author.length())>80)author=author.substring(0,author.offsetByCodePoints(0,79))+"…";
        String preview = (author.isEmpty()?"Chưa xác định Dev":"Dev: "+author)+" · Nhấn để xem chi tiết";
        int page = 0, created = 0, updated = 0;
        Page<LlDeveloper> recipients;
        do {
            recipients = developers.findByStatusOrderByIdAsc(1, PageRequest.of(page++, 200));
            for (LlDeveloper recipient : recipients) {
                Optional<LlDeveloper> locked = developers.lockById(recipient.getId());
                if (!locked.isPresent() || !Integer.valueOf(1).equals(locked.get().getStatus())) continue;
                java.util.List<LlNotification> existing = em.createQuery("select n from LlNotification n where n.idDeveloper=:developer and n.keyDedupe=:key", LlNotification.class)
                        .setParameter("developer", recipient.getId()).setParameter("key", key).setLockMode(LockModeType.PESSIMISTIC_WRITE).setMaxResults(1).getResultList();
                if (!existing.isEmpty()) {
                    LlNotification notice = existing.get(0);
                    boolean finalResult=analysis!=null||LlAnalysisJob.DEAD.equals(analysisStatus);
                    if(finalResult&&!title.equals(notice.getTitle())&&notice.getReadDate()==null){
                        // Fence any old in-flight send by changing its title and lease; keep one inbox row.
                        notice.setStatusPush("PENDING");notice.setCountPush(0);notice.setNextPushDate(now);
                        notice.setPushDate(null);notice.setErrorPush(null);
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
        log.info("NOTIFICATIONS_PREPARED logId={} analyzed={} created={} updated={}", error.getId(), analysis != null, created, updated);
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
