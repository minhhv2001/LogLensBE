package com.loglens.oracle.dao;

import com.loglens.service.dashboard.model.response.DashboardResponse.PriorityError;
import com.loglens.service.dashboard.model.response.DashboardResponse.ProjectBucket;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.stereotype.Repository;

import javax.persistence.EntityManager;
import javax.persistence.Query;
import javax.persistence.TemporalType;
import javax.persistence.TypedQuery;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Oracle aggregates only; no complete stack traces or per-event collection is loaded for charts.
 */
@Repository
public class DashboardDao {
    private final EntityManager em;

    public DashboardDao(EntityManager em) {
        this.em = em;
    }

    private static final String PROJECT_FROM = " from LlErrorLog e left join LlProject p on p.id=e.idProject";
    private static final String TIME = "coalesce(e.lastOccurredDate,e.occurredDate,e.receivedDate)";
    private static final String PRIORITY = " and e.status in (1,2) and a.engine='AI' and a.severity in ('CRITICAL','HIGH')";

    private static String where(Collection<Long> projectId, String environment, boolean nativeSql) {
        String result = nativeSql ? " where e.IS_SIMULATED=0 and coalesce(e.LAST_OCCURRED_DATE,e.OCCURRED_DATE,e.RECEIVED_DATE)>=:fromDate and coalesce(e.LAST_OCCURRED_DATE,e.OCCURRED_DATE,e.RECEIVED_DATE)<=:toDate"
                : " where e.isSimulated=0 and " + TIME + ">=:fromDate and " + TIME + "<=:toDate";
        if (projectId != null)
            result += nativeSql ? " and e.ID_PROJECT in (:projectId)" : " and e.idProject in (:projectId)";
        if (environment != null)
            result += nativeSql ? " and e.ENVIRONMENT=:environment" : " and e.environment=:environment";
        return result;
    }

    private static <Q extends Query> Q bind(Q query, Collection<Long> projectId, String environment,
            Instant from, Instant to, boolean nativeSql) {
        if (nativeSql) {
            query.setParameter("fromDate", Timestamp.from(from), TemporalType.TIMESTAMP);
            query.setParameter("toDate", Timestamp.from(to), TemporalType.TIMESTAMP);
        } else {
            query.setParameter("fromDate", from);
            query.setParameter("toDate", to);
        }
        if (projectId != null) query.setParameter("projectId", projectId);
        if (environment != null) query.setParameter("environment", environment);
        return query;
    }

    public Map<Integer, Long> trend(Collection<Long> projectId, String environment, Instant from, Instant to,
            Instant origin, int bucketSeconds) {
        // Origin is a whole second. Oracle DATE subtraction is rounded to recover exact whole seconds,
        // then FLOOR chooses the bucket. Original TIMESTAMP filters keep microsecond boundaries intact.
        String bucket = "floor(round((cast(coalesce(e.LAST_OCCURRED_DATE,e.OCCURRED_DATE,e.RECEIVED_DATE) as date)-cast(:bucketOrigin as date))*86400)/:bucketSeconds)";
        // Compute the bind-dependent expression once. Oracle treats repeated JDBC bind
        // positions in SELECT and GROUP BY as different expressions (ORA-00979).
        String sql = "select timeline.BUCKET_NO,count(*) from (select " + bucket + " as BUCKET_NO from LL_ERROR_LOG e"
                + where(projectId, environment, true) +
                ") timeline group by timeline.BUCKET_NO order by timeline.BUCKET_NO";
        Query query = bind(em.createNativeQuery(sql), projectId, environment, from, to, true);
        query.setParameter("bucketOrigin", Timestamp.from(origin), TemporalType.TIMESTAMP);
        query.setParameter("bucketSeconds", bucketSeconds);
        Map<Integer, Long> result = new LinkedHashMap<>();
        for (Object value : query.getResultList()) {
            Object[] row = (Object[]) value;
            result.put(((Number) row[0]).intValue(), ((Number) row[1]).longValue());
        }
        return result;
    }

    public List<ProjectBucket> byProject(Collection<Long> projectId, String environment, Instant from,
            Instant to, long total) {
        String hql =
                "select e.idProject,p.codeProject,count(e.id)" + PROJECT_FROM + where(projectId, environment, false)
                        + " group by e.idProject,p.codeProject order by count(e.id) desc,e.idProject asc";
        TypedQuery<Object[]> query = bind(em.createQuery(hql, Object[].class), projectId, environment, from, to, false);
        query.setMaxResults(99);
        Map<String, Long> grouped = new LinkedHashMap<>();
        List<ProjectBucket> result = new ArrayList<>();
        long shown = 0;
        int loaded = 0;
        for (Object[] row : query.getResultList()) {
            loaded++;
            long count = ((Number) row[2]).longValue();
            shown += count;
            String name = row[1] == null ? "Dự án #" + row[0] : String.valueOf(row[1]);
            grouped.put(name, grouped.getOrDefault(name, 0L) + count);
        }
        if (shown > total || (shown < total && loaded < 99))
            throw new DataRetrievalFailureException("DASHBOARD_PROJECT_TOTAL_INCONSISTENT");
        for (Map.Entry<String, Long> entry : grouped.entrySet())
            result.add(new ProjectBucket(entry.getKey(), entry.getValue()));
        result.sort(Comparator.comparingLong(ProjectBucket::getCount).reversed()
                .thenComparing(ProjectBucket::getProject));
        if (total > shown) result.add(new ProjectBucket("Khác", total - shown));
        return result;
    }

    public long priorityTotal(Collection<Long> projectId, String environment, Instant from, Instant to) {
        String hql = "select count(e.id)" + PROJECT_FROM + " join LlAiAnalysis a on a.idLog=e.id" +
                where(projectId, environment, false) + PRIORITY;
        return bind(em.createQuery(hql, Long.class), projectId, environment, from, to, false).getSingleResult();
    }

    public List<PriorityError> priority(Collection<Long> projectId, String environment, Instant from,
            Instant to) {
        String hql = "select e.id,p.codeProject,e.environment,substring(a.summary,1,500),a.severity,e.status,"
                + TIME + ",d.nameDeveloper,e.nameClass,e.nameMethod,e.nameFile,e.lineNumber"
                + PROJECT_FROM +
                " join LlAiAnalysis a on a.idLog=e.id left join LlDeveloper d on d.id=e.idAssignedDeveloper"
                + where(projectId, environment, false) + PRIORITY
                + " order by case when a.severity='CRITICAL' then 0 else 1 end,"
                + " case when e.environment='PRODUCTION' then 0 when e.environment='STAGING' then 1 else 2 end,"
                + TIME + " desc,e.id desc";
        TypedQuery<Object[]> query = bind(em.createQuery(hql, Object[].class), projectId, environment, from, to, false);
        query.setMaxResults(5);
        List<PriorityError> result = new ArrayList<>();
        for (Object[] r : query.getResultList())
            result.add(new PriorityError(String.valueOf(r[0]), r[1] == null ? "Chưa xác định" : String.valueOf(r[1]),
                    (String) r[2], (String) r[3], (String) r[4],
                    ((Number) r[5]).intValue() == 2 ? "IN_PROGRESS" : "NEW", ((Instant) r[6]).toEpochMilli(),
                    (String) r[7], (String) r[8], (String) r[9], (String) r[10],
                    r[11] == null ? null : ((Number) r[11]).longValue()));
        return result;
    }
}
