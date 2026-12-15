package com.loglens.service;

import lombok.extern.log4j.Log4j2;


import com.loglens.config.ProcessingProperties;
import com.loglens.integration.ProcessingFailure;
import com.loglens.oracle.entity.*;
import com.loglens.oracle.repository.*;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Attempt and next-push timestamp provide a lease/fence using existing columns.
 */
@Service
@Log4j2
public class NotificationDeliveryService {
    public static final class Delivery {
        public final Long id, logId, recipientId;
        public final int attempt;
        public final Instant lease;
        public final String token, title;
        public final boolean eligible;

        public Delivery(Long id, Long logId, int attempt, Instant lease, String token, boolean eligible) {
            this(id, logId, attempt, lease, token, eligible, null);
        }

        public Delivery(Long id, Long logId, int attempt, Instant lease, String token, boolean eligible, Long recipientId) {
            this(id,logId,attempt,lease,token,eligible,recipientId,null);
        }

        public Delivery(Long id,Long logId,int attempt,Instant lease,String token,boolean eligible,Long recipientId,String title) {
            this.title=title;
            this.id = id;
            this.logId = logId;
            this.attempt = attempt;
            this.lease = lease;
            this.token = token;
            this.eligible = eligible;
            this.recipientId = recipientId;
        }
    }

    private final LlNotificationRepository notifications;
    private final LlDeveloperRepository developers;
    private final ProcessingProperties properties;
    private final TransactionTemplate tx;
    @javax.persistence.PersistenceContext
    private javax.persistence.EntityManager em;

    public NotificationDeliveryService(LlNotificationRepository notifications, LlDeveloperRepository developers, ProcessingProperties properties, PlatformTransactionManager manager) {
        this.notifications = notifications;
        this.developers = developers;
        this.properties = properties;
        tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Optional<Delivery> claimNext() {
        return tx.execute(status -> {
            Instant now = AnalysisQueueService.now();
            for (LlNotification candidate : notifications.findPushClaimable(now, PageRequest.of(0, 10))) {
                if (candidate.getCountPush() >= properties.getPush().getMaxAttempts()) {
                    if (notifications.retireExhaustedPush(candidate.getId(), now, properties.getPush().getMaxAttempts()) == 1)
                        log.warn("PUSH_EXHAUSTED notificationId={} logId={} attempts={}", candidate.getId(), candidate.getIdLog(), candidate.getCountPush());
                    continue;
                }
                Instant expires = now.plusSeconds(properties.getPush().getLeaseSeconds());
                if (notifications.claimPush(candidate.getId(), now, expires, properties.getPush().getMaxAttempts()) != 1)
                    continue;
                LlNotification notification = notifications.findById(candidate.getId()).orElseThrow(() -> new IllegalStateException("CLAIMED_NOTIFICATION_MISSING"));
                Optional<LlDeveloper> developer = developers.findById(notification.getIdDeveloper());
                String token = developer.isPresent() ? developer.get().getFcmToken() : null;
                boolean eligible = developer.isPresent() && Integer.valueOf(1).equals(developer.get().getStatus()) && token != null && !token.trim().isEmpty();
                return Optional.of(new Delivery(notification.getId(), notification.getIdLog(), notification.getCountPush(), expires, token, eligible, notification.getIdDeveloper(),notification.getTitle()));
            }
            return Optional.empty();
        });
    }

    public java.util.Map<String,String> preview(Delivery delivery){
        return tx.execute(status->{
            java.util.Map<String,String> display=new java.util.LinkedHashMap<>();
            java.util.List<Object[]> rows=em.createQuery("select p.codeProject,e.environment,coalesce(author.nameDeveloper,e.nameCodeAuthor),a.severity,j.status,n.title,e.idPreviousLog,n.keyDedupe,e.status,coalesce(e.statusChangedDate,e.receivedDate,e.createdDate),assignee.nameDeveloper,e.idAssignedDeveloper from LlErrorLog e left join LlProject p on p.id=e.idProject left join LlDeveloper author on author.id=e.idCodeAuthor left join LlAiAnalysis a on a.idLog=e.id left join LlAnalysisJob j on j.idLog=e.id join LlNotification n on n.idLog=e.id left join LlDeveloper assignee on assignee.id=e.idAssignedDeveloper where e.id=:id and n.id=:notice",Object[].class)
                .setParameter("id",delivery.logId).setParameter("notice",delivery.id).setMaxResults(1).getResultList();
            if(!rows.isEmpty()){
                Object[] row=rows.get(0);
                if(delivery.title!=null&&!delivery.title.equals(row[5]))throw new ProcessingFailure("PUSH_SUPERSEDED",0,true);
                display.put("project",compact(row[0],50));display.put("environment",compact(row[1],20));display.put("codeAuthor",compact(row[2],80));display.put("severity",row[3]==null?"UNKNOWN":String.valueOf(row[3]));display.put("analysisStatus",row[4]==null?"PENDING":String.valueOf(row[4]));if(row[6]!=null)display.put("previousIncidentId",String.valueOf(row[6]));
                com.loglens.util.ReminderKey.Info reminder=com.loglens.util.ReminderKey.parse((String)row[7]);
                if(reminder!=null){
                    int phase=((Number)row[8]).intValue();java.time.Instant since=(java.time.Instant)row[9];boolean unclaimed="UNCLAIMED".equals(reminder.reason);
                    if(phase!=(unclaimed?1:2)||since==null||since.toEpochMilli()!=reminder.since||unclaimed&&(row[11]!=null||!"CRITICAL".equals(row[3])))throw new ProcessingFailure("REMINDER_NO_LONGER_DUE",0,true);
                    display.put("notificationType","REMINDER");display.put("reminderReason",reminder.reason);display.put("reminderAt",String.valueOf(reminder.at));display.put("reminderSince",String.valueOf(reminder.since));display.put("assignedDeveloper",compact(row[10],80));
                }
                com.loglens.util.SpikeAlertKey.Info spike=com.loglens.util.SpikeAlertKey.parse((String)row[7]);
                if(spike!=null){display.put("notificationType","SPIKE");display.put("spikeCount",String.valueOf(spike.count));display.put("spikeWindowSeconds",String.valueOf(spike.windowSeconds));display.put("spikeAt",String.valueOf(spike.at));}
            }
            return display;
        });
    }
    private static String compact(Object value,int max){
        String text=value==null?"":String.valueOf(value).replaceAll("\\s+"," ").trim();int count=text.codePointCount(0,text.length());
        return count<=max?text:text.substring(0,text.offsetByCodePoints(0,max-1))+"…";
    }

    public boolean sent(Delivery delivery) {
        return finish(delivery, "SENT", AnalysisQueueService.now(), null, 0);
    }

    public boolean skipped(Delivery delivery) {
        return finish(delivery, "SKIPPED", null, "DEVICE_OR_ACCOUNT_NOT_AVAILABLE", 0);
    }

    public boolean failed(Delivery delivery, ProcessingFailure error) {
        if ("FCM_DEVICE_UNREGISTERED".equals(error.getMessage()))
            return finish(delivery, "SKIPPED", null, error.getMessage(), 0);
        boolean dead = error.isPermanent() || delivery.attempt >= properties.getPush().getMaxAttempts();
        long delay = Math.min(3600L, (long) properties.getPush().getRetryDelaySeconds() * (1L << Math.min(10, Math.max(0, delivery.attempt - 1))));
        return finish(delivery, dead ? "FAILED" : "PENDING", null, error.getMessage(), Math.max(delay, error.getRetryAfterSeconds()));
    }

    private boolean finish(Delivery delivery, String state, Instant sent, String error, long delay) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            Instant now = AnalysisQueueService.now();
            if(delivery.title!=null)return notifications.finishPush(delivery.id,delivery.attempt,delivery.lease,state,now.plusSeconds(delay),sent,error,now,delivery.title)==1;
            return notifications.finishPush(delivery.id, delivery.attempt, delivery.lease, state, now.plusSeconds(delay), sent, error, now) == 1;
        }));
    }
}
