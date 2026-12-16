package com.loglens.oracle.dao;

import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Truy cập dữ liệu Oracle; dùng transaction của service gọi vào.
 */
@Repository
public class IncidentReadDao {
    private final EntityManager em;

    public IncidentReadDao(EntityManager em) {
        this.em = em;
    }

    private static final String JOINS = " from LlErrorLog e left join LlAiAnalysis a on a.idLog=e.id left join LlProject p on p.id=e.idProject left join LlDeveloper d on d.id=e.idAssignedDeveloper left join LlAnalysisJob j on j.idLog=e.id";

    private static final String PREVIEW =
            "select e.id,e.environment,e.nameFunction,e.nameCodeAuthor,"
                    + "case when e.sourceCodeAuthor='GIT' and e.idCodeAuthor is null then 'GIT_EMAIL' "
                    + "when e.sourceCodeAuthor='GIT' then 'GIT_MAPPED' else e.sourceCodeAuthor end,"
                    + "e.hostSource,e.versionRelease,"
                    +
                    "e.occurredDate,e.receivedDate,e.createdDate,e.modifiedDate,e.modifiedEpochMs,e.typeException,e.status,e.isSimulated,p.codeProject,d.nameDeveloper,"
                    +
                    "substring(a.summary,1,1000),a.severity,a.durationMs,j.status,e.occurrenceCount,e.lastOccurredDate,e.lastReceivedDate,substring(e.messageException,1,1000),e.idPreviousLog,e.statusChangedDate,e.reminderDate";

    public List<Object[]> findReadStates(Long developerId, Set<Long> ids) {
        return em.createQuery(
                "select n.idLog,min(n.readDate),max(n.id) from LlNotification n where n.idDeveloper=:developer and n.idLog in (:ids) group by n.idLog",
                Object[].class).setParameter("developer", developerId).setParameter("ids", ids).getResultList();
    }

    public List<String> findLatestSpikeKeys(Long developerId, Long id) {
        return em.createQuery(
                        "select n.keyDedupe from LlNotification n where n.idDeveloper=:developer and n.idLog=:log and n.keyDedupe like 'spike:%' order by n.createdDate desc,n.id desc",
                        String.class).setParameter("developer", developerId).setParameter("log", id).setMaxResults(1)
                .getResultList();
    }

    public List<Object[]> findPreviews(StringBuilder where, Map<String, Object> parameters, int limit) {
        TypedQuery<Object[]> query = em.createQuery(PREVIEW + JOINS + where + " order by e.id desc", Object[].class);
        parameters.forEach(query::setParameter);
        query.setMaxResults(limit + 1);
        return query.getResultList();
    }

    public List<Object[]> findDetail(Long id) {
        return em.createQuery("select e,a,p.codeProject,d.nameDeveloper,j.status" + JOINS + " where e.id=:id",
                Object[].class).setParameter("id", id).setMaxResults(1).getResultList();
    }
}
