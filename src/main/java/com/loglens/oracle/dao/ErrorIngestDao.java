package com.loglens.oracle.dao;

import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.entity.LlProject;
import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;

/**
 * Truy cập dữ liệu Oracle; dùng transaction của service gọi vào.
 */
@Repository
public class ErrorIngestDao {
    private final EntityManager em;

    public ErrorIngestDao(EntityManager em) {
        this.em = em;
    }

    private static final String SMALL = "select e.id,e.codeEvent,e.environment,e.occurredDate,e.receivedDate,e.status,e.occurrenceCount,e.lastOccurredDate,e.lastReceivedDate,e.keyHash,e.idPreviousLog,e.spikeAlertDate";

    public List<Object[]> findLegacyEvent(LlProject project, LlErrorLog incoming) {
        return em.createQuery(SMALL + " from LlErrorLog e where e.idProject=:project and e.codeEvent=:event",
                        Object[].class)
                .setParameter("project", project.getId()).setParameter("event", incoming.getCodeEvent())
                .setMaxResults(1).getResultList();
    }

    public List<Object[]> findOpenGroup(LlProject project, String fingerprint, String period, Instant now) {
        return em.createQuery(SMALL +
                                " from LlErrorLog e where e.idProject=:project and e.fingerprint=:fingerprint and e.dedupePeriod=:period"
                                +
                                " and e.isSimulated=0 and e.status in (1,2) and e.dedupeUntilDate>=:now order by e.lastReceivedDate desc,e.id desc",
                        Object[].class)
                .setParameter("project", project.getId()).setParameter("fingerprint", fingerprint)
                .setParameter("period", period).setParameter("now", now).setMaxResults(1).getResultList();
    }

    public int aggregateOpenGroup(LlErrorLog group, Instant last, Instant now, Instant until) {
        return em.createQuery(
                        "update LlErrorLog e set e.occurrenceCount=e.occurrenceCount+1,e.lastOccurredDate=:occurred,e.lastReceivedDate=:now,e.dedupeUntilDate=:until,"
                                +
                                "e.modifiedDate=:now,e.modifiedEpochMs=case when e.modifiedEpochMs>=:epoch then e.modifiedEpochMs+1 else :epoch end,e.versionNo=e.versionNo+1 where e.id=:id and e.status in (1,2)")
                .setParameter("occurred", last).setParameter("now", now).setParameter("until", until)
                .setParameter("epoch", now.toEpochMilli()).setParameter("id", group.getId()).executeUpdate();
    }

    public Long previousResolved(Long project, LlErrorLog incoming, String fingerprint) {
        String root =
                incoming.getTypeRootException() == null ? incoming.getTypeException() : incoming.getTypeRootException();
        boolean located = incoming.getNameClass() != null && !incoming.getNameClass().isEmpty() &&
                incoming.getNameMethod() != null && !incoming.getNameMethod().isEmpty() && root != null &&
                !root.isEmpty() && specificLocation(incoming);
        String same = "e.fingerprint=:fingerprint";
        // Source function + exception + class + method survive line shifts and release changes.
        // Unknown stack formats use only the conservative full fingerprint.
        if (located)
            same += " or (e.nameClass=:className and e.nameMethod=:methodName and coalesce(e.typeRootException,e.typeException)=:rootType and " +
                    (incoming.getNameFunction() == null ? "e.nameFunction is null" : "e.nameFunction=:functionName") +
                    ")";
        TypedQuery<Long> query = em.createQuery(
                        "select e.id from LlErrorLog e where e.idProject=:project and e.environment=:environment and e.status=3 and e.isSimulated=0 and coalesce(e.resolvedDate,e.modifiedDate)<=:occurred and (" +
                                same + ") order by coalesce(e.resolvedDate,e.modifiedDate) desc,e.id desc", Long.class)
                .setParameter("project", project).setParameter("environment", incoming.getEnvironment())
                .setParameter("occurred", incoming.getOccurredDate()).setParameter("fingerprint", fingerprint);
        if (located) {
            query.setParameter("className", incoming.getNameClass())
                    .setParameter("methodName", incoming.getNameMethod()).setParameter("rootType", root);
            if (incoming.getNameFunction() != null) query.setParameter("functionName", incoming.getNameFunction());
        }
        List<Long> previous = query.setMaxResults(1).getResultList();
        return previous.isEmpty() ? null : previous.get(0);
    }

    private boolean specificLocation(LlErrorLog log) {
        if (log.getNameFunction() != null && !log.getNameFunction().isEmpty()) return true;
        for (String prefix : new String[]{"java.", "javax.", "jakarta.", "jdk.", "sun.", "org.springframework.", "org.hibernate.", "org.apache.", "com.zaxxer.", "oracle."})
            if (log.getNameClass().startsWith(prefix)) return false;
        return true;
    }

    public List<Object[]> findSummary(Long id) {
        return em.createQuery(SMALL + " from LlErrorLog e where e.id=:id", Object[].class).setParameter("id", id)
                .setMaxResults(1).getResultList();
    }
}
