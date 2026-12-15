package com.loglens.service;

import java.time.Instant;
import java.util.List;
import javax.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;
import lombok.extern.log4j.Log4j2;

/** Claims one overdue stage and publishes in the same transaction; safe across backend instances. */
@Service @Log4j2
public class IncidentReminderService {
    private static final String SINCE="coalesce(e.statusChangedDate,e.receivedDate,e.createdDate)";
    private static final String DUE="e.isSimulated=0 and (e.reminderDate is null or e.reminderDate<=:repeatBefore) and ((e.status=1 and e.idAssignedDeveloper is null and "+SINCE+"<=:unclaimedBefore and exists (select a.id from LlAiAnalysis a where a.idLog=e.id and a.severity='CRITICAL')) or (e.status=2 and "+SINCE+"<=:processingBefore))";
    private final EntityManager em;private final IncidentNotificationPublisher publisher;private final TransactionTemplate tx;
    @Value("${loglens.reminder.unclaimed-seconds:900}")private long unclaimedSeconds=900;
    @Value("${loglens.reminder.processing-seconds:14400}")private long processingSeconds=14400;
    @Value("${loglens.reminder.repeat-seconds:3600}")private long repeatSeconds=3600;
    public IncidentReminderService(EntityManager em,IncidentNotificationPublisher publisher,PlatformTransactionManager manager){this.em=em;this.publisher=publisher;tx=new TransactionTemplate(manager);tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);}
    public boolean next(){
        return Boolean.TRUE.equals(tx.execute(status->{
            Instant now=AnalysisQueueService.now(),unclaimed=now.minusSeconds(Math.max(60,unclaimedSeconds)),processing=now.minusSeconds(Math.max(60,processingSeconds)),repeat=now.minusSeconds(Math.max(60,repeatSeconds));
            List<Object[]> candidates=em.createQuery("select e.id,e.status,"+SINCE+" from LlErrorLog e where "+DUE+" order by coalesce(e.reminderDate,e.receivedDate,e.createdDate),e.id",Object[].class).setParameter("repeatBefore",repeat).setParameter("unclaimedBefore",unclaimed).setParameter("processingBefore",processing).setMaxResults(1).getResultList();
            if(candidates.isEmpty())return false;Object[] candidate=candidates.get(0);Long id=(Long)candidate[0];int phase=((Number)candidate[1]).intValue();Instant since=(Instant)candidate[2];
            int claimed=em.createQuery("update LlErrorLog e set e.reminderDate=:now where e.id=:id and e.status=:phase and "+DUE).setParameter("now",now).setParameter("id",id).setParameter("phase",phase).setParameter("repeatBefore",repeat).setParameter("unclaimedBefore",unclaimed).setParameter("processingBefore",processing).executeUpdate();
            if(claimed==1){String reason=phase==1?"UNCLAIMED":"IN_PROGRESS";publisher.reminder(id,reason,since,now);log.warn("INCIDENT_REMINDER logId={} reason={} ageSeconds={}",id,reason,Math.max(0,now.getEpochSecond()-since.getEpochSecond()));}
            return true;
        }));
    }
}
