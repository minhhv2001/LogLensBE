package com.loglens.oracle.dao;

import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import java.time.Instant;
import java.util.List;

/**
 * Truy cập dữ liệu Oracle; dùng transaction của service gọi vào.
 */
@Repository
public class IncidentReminderDao {
    private final EntityManager em;

    public IncidentReminderDao(EntityManager em) {
        this.em = em;
    }

    private static final String SINCE = "coalesce(e.statusChangedDate,e.receivedDate,e.createdDate)";

    private static final String DUE =
            "e.isSimulated=0 and e.reminderDate is null and " +
                    "exists (select a.id from LlAiAnalysis a where a.idLog=e.id and a.severity='CRITICAL') and " +
                    "not exists (select n.id from LlNotification n where n.idLog=e.id and n.keyDedupe like 'reminder:%') and " +
                    "((e.status=1 and e.idAssignedDeveloper is null and " +
                    SINCE +
                    "<=:unclaimedBefore) or (e.status=2 and " +
                    SINCE + "<=:processingBefore))";

    public List<Object[]> findDue(Instant unclaimed, Instant processing) {
        return em.createQuery("select e.id,e.status," + SINCE + " from LlErrorLog e where " + DUE +
                        " order by coalesce(e.reminderDate,e.receivedDate,e.createdDate),e.id", Object[].class)
                .setParameter("unclaimedBefore", unclaimed)
                .setParameter("processingBefore", processing).setMaxResults(1).getResultList();
    }

    public int claim(Instant now, Long id, int phase, Instant unclaimed, Instant processing) {
        return em.createQuery(
                        "update LlErrorLog e set e.reminderDate=:now where e.id=:id and e.status=:phase and " + DUE)
                .setParameter("now", now).setParameter("id", id).setParameter("phase", phase)
                .setParameter("unclaimedBefore", unclaimed)
                .setParameter("processingBefore", processing).executeUpdate();
    }
}
