package com.loglens.oracle.dao;

import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.entity.LlNotification;
import com.loglens.service.notification.model.object.PushDelivery;
import com.loglens.util.ReminderKey;
import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import javax.persistence.Query;
import javax.persistence.TemporalType;
import javax.persistence.TypedQuery;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Truy cập dữ liệu Oracle; dùng transaction của service gọi vào.
 */
@Repository
public class NotificationDao {
    private final EntityManager em;

    public NotificationDao(EntityManager em) {
        this.em = em;
    }

    private static final String BASE = " from LlNotification n join LlErrorLog e on e.id=n.idLog left join LlProject p on p.id=e.idProject left join LlAiAnalysis a on a.idLog=e.id left join LlDeveloper author on author.id=e.idCodeAuthor left join LlAnalysisJob j on j.idLog=e.id left join LlDeveloper assignee on assignee.id=e.idAssignedDeveloper";

    public static final String OWN = " where n.idDeveloper=:developer and e.isSimulated=0";

    public List<Object[]> findPage(StringBuilder where, Map<String, Object> args, Long after, int limit) {
        TypedQuery<Object[]> query = em.createQuery(
                "select n.id,n.idLog,n.title,substring(n.content,1,2000),n.createdDate,n.readDate,p.codeProject,e.environment,a.severity,coalesce(author.nameDeveloper,e.nameCodeAuthor),j.status,e.idPreviousLog,n.keyDedupe,assignee.nameDeveloper,e.status,coalesce(e.statusChangedDate,e.receivedDate,e.createdDate),e.idAssignedDeveloper" +
                        BASE + where + (after == null ? " order by n.id desc" : " order by n.id asc"), Object[].class);
        args.forEach(query::setParameter);
        return query.setMaxResults(limit + 1).getResultList();
    }

    public Long countOwned(LlDeveloper developer, Long id) {
        return em.createQuery("select count(n.id)" + BASE + OWN + " and n.id=:id", Long.class)
                .setParameter("developer", developer.getId()).setParameter("id", id).getSingleResult();
    }

    public List<Object[]> findIncident(Long incidentId) {
        return em.createQuery(
                "select e.id,p.codeProject,e.environment,a.severity,j.status,e.idPreviousLog from LlErrorLog e left join LlProject p on p.id=e.idProject left join LlAiAnalysis a on a.idLog=e.id left join LlAnalysisJob j on j.idLog=e.id where e.id=:id and e.isSimulated=0",
                Object[].class).setParameter("id", incidentId).setMaxResults(1).getResultList();
    }

    public Long countIncidentNotices(LlDeveloper developer, Long incidentId) {
        return em.createQuery(
                        "select count(n.id) from LlNotification n where n.idDeveloper=:developer and n.idLog=:log", Long.class)
                .setParameter("developer", developer.getId()).setParameter("log", incidentId).getSingleResult();
    }

    public void saveReadReceipt(LlNotification notice) {
        em.persist(notice);
        em.flush();
    }

    public int markRead(LlDeveloper developer, String condition, Long target, Long boundary) {
        Query query = em.createNativeQuery(
                        "update LL_NOTIFICATION n set n.READ_DATE=:now,n.MODIFIED_DATE=:now where n.ID_DEVELOPER=:developer and n.READ_DATE is null" +
                                condition + (boundary == null ? "" : " and n.ID<=:boundary") +
                                " and exists (select 1 from LL_ERROR_LOG e where e.ID=n.ID_LOG and e.IS_SIMULATED=0)")
                .setParameter("now", Timestamp.from(Instant.now()), TemporalType.TIMESTAMP)
                .setParameter("developer", developer.getId()).setParameter("target", target);
        if (boundary != null) query.setParameter("boundary", boundary);
        return query.executeUpdate();
    }

    public Long countUnread(LlDeveloper developer) {
        return em.createQuery("select count(n.id)" + BASE + OWN + " and n.readDate is null", Long.class)
                .setParameter("developer", developer.getId()).getSingleResult();
    }

    public Long latestId(LlDeveloper developer) {
        return em.createQuery("select max(n.id)" + BASE + OWN, Long.class).setParameter("developer", developer.getId())
                .getSingleResult();
    }

    public List<Object[]> findDeliveryPreview(PushDelivery delivery) {
        return em.createQuery(
                        "select p.codeProject,e.environment,coalesce(author.nameDeveloper,e.nameCodeAuthor),a.severity,j.status,n.title,e.idPreviousLog,n.keyDedupe,e.status,coalesce(e.statusChangedDate,e.receivedDate,e.createdDate),assignee.nameDeveloper,e.idAssignedDeveloper,n.readDate from LlErrorLog e left join LlProject p on p.id=e.idProject left join LlDeveloper author on author.id=e.idCodeAuthor left join LlAiAnalysis a on a.idLog=e.id left join LlAnalysisJob j on j.idLog=e.id join LlNotification n on n.idLog=e.id left join LlDeveloper assignee on assignee.id=e.idAssignedDeveloper where e.id=:id and n.id=:notice",
                        Object[].class)
                .setParameter("id", delivery.logId).setParameter("notice", delivery.id).setMaxResults(1)
                .getResultList();
    }

    public List<LlNotification> findByDedupeKey(LlDeveloper recipient, String key) {
        return em.createQuery("select n from LlNotification n where n.idDeveloper=:developer and n.keyDedupe=:key",
                        LlNotification.class)
                .setParameter("developer", recipient.getId()).setParameter("key", key)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).setMaxResults(1).getResultList();
    }

    public List<Object[]> findSpikeMetadata(Long logId) {
        return em.createQuery(
                "select e.environment,e.nameCodeAuthor,e.idPreviousLog,a.severity,j.status from LlErrorLog e left join LlAiAnalysis a on a.idLog=e.id left join LlAnalysisJob j on j.idLog=e.id where e.id=:id",
                Object[].class).setParameter("id", logId).setMaxResults(1).getResultList();
    }

    public List<Object[]> findReminderMetadata(Long logId) {
        return em.createQuery(
                "select p.codeProject,e.environment,e.idPreviousLog,a.severity,j.status,d.nameDeveloper from LlErrorLog e left join LlProject p on p.id=e.idProject left join LlAiAnalysis a on a.idLog=e.id left join LlAnalysisJob j on j.idLog=e.id left join LlDeveloper d on d.id=e.idAssignedDeveloper where e.id=:id",
                Object[].class).setParameter("id", logId).setMaxResults(1).getResultList();
    }

    public boolean reminderStageExists(Long developerId, Long logId, String reason, long since) {
        return !em.createQuery(
                        "select n.id from LlNotification n where n.idDeveloper=:developer and n.idLog=:log and n.keyDedupe like :stage",
                        Long.class)
                .setParameter("developer", developerId).setParameter("log", logId)
                .setParameter("stage", ReminderKey.stagePattern(logId, reason, since))
                .setMaxResults(1).getResultList().isEmpty();
    }

    public boolean hasNewerReminder(Long notificationId, ReminderKey.Info reminder) {
        return !em.createQuery(
                        "select newer.id from LlNotification older, LlNotification newer where older.id=:notice and newer.idDeveloper=older.idDeveloper and newer.idLog=older.idLog and newer.id>older.id and newer.keyDedupe like :stage",
                        Long.class)
                .setParameter("notice", notificationId)
                .setParameter("stage", ReminderKey.stagePattern(reminder.logId, reminder.reason, reminder.since))
                .setMaxResults(1).getResultList().isEmpty();
    }

    public int skipPendingReminders(Long id, Instant changedAt) {
        return em.createQuery(
                        "update LlNotification n set n.statusPush='SKIPPED',n.errorPush='INCIDENT_STATUS_CHANGED',n.modifiedDate=:now where n.idLog=:log and n.statusPush='PENDING' and n.keyDedupe like 'reminder:%'")
                .setParameter("now", changedAt).setParameter("log", id).executeUpdate();
    }
}
