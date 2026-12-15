package com.loglens.oracle.dao;

import com.loglens.oracle.entity.LlAiAnalysis;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.service.dashboard.model.object.DashboardSummary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Truy vấn lọc lỗi; mọi giá trị đầu vào đều truyền bằng bind parameter.
 */
@Repository
@Transactional(readOnly = true)
public class LlErrorLogDao {
    private final EntityManager entityManager;

    public LlErrorLogDao(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public Page<LlErrorLog> search(Long idProject, Integer status, Instant fromDate, Instant toDate,
            Pageable pageable) {
        return filter(idProject, status, null, null, fromDate, toDate, false, pageable);
    }

    public Page<LlErrorLog> searchAnalyzed(Long idProject, Integer status, Instant fromDate, Instant toDate,
            Pageable pageable) {
        return filter(idProject, status, null, null, fromDate, toDate, true, pageable);
    }

    public Page<LlErrorLog> search(Long idProject, Integer status, String environment, String severity,
            Instant fromDate, Instant toDate, Pageable pageable) {
        return filter(idProject, status, environment, severity, fromDate, toDate, false, pageable);
    }

    public Page<LlErrorLog> searchAnalyzed(Long idProject, Integer status, String environment, String severity,
            Instant fromDate, Instant toDate, Pageable pageable) {
        return filter(idProject, status, environment, severity, fromDate, toDate, true, pageable);
    }

    /**
     * Thống kê từng log, không nhân số lượng khi join kết quả AI duy nhất theo ID_LOG.
     */
    public DashboardSummary dashboard(Collection<Long> idProject, String environment, Instant fromDate,
            Instant toDate) {
        StringBuilder where = new StringBuilder(
                " from LlErrorLog e left join LlAiAnalysis a on a.idLog = e.id where e.isSimulated = 0");
        Map<String, Object> parameters = new LinkedHashMap<>();
        if (idProject != null) {
            where.append(" and e.idProject in (:idProject)");
            parameters.put("idProject", idProject);
        }
        if (environment != null) {
            where.append(" and e.environment = :environment");
            parameters.put("environment", LlErrorLog.normalizeEnvironment(environment));
        }
        if (fromDate != null) {
            where.append(" and coalesce(e.lastOccurredDate, e.occurredDate, e.receivedDate) >= :fromDate");
            parameters.put("fromDate", fromDate);
        }
        if (toDate != null) {
            where.append(" and coalesce(e.lastOccurredDate, e.occurredDate, e.receivedDate) <= :toDate");
            parameters.put("toDate", toDate);
        }
        String select = "select count(e.id), sum(case when a.id is not null then 1 else 0 end),"
                + " sum(case when e.status = 1 then 1 else 0 end),"
                + " sum(case when e.status = 2 then 1 else 0 end),"
                + " sum(case when e.status = 3 then 1 else 0 end),"
                + " sum(case when a.severity = 'CRITICAL' then 1 else 0 end),"
                + " sum(case when a.severity = 'HIGH' then 1 else 0 end),"
                + " sum(case when a.severity = 'MEDIUM' then 1 else 0 end),"
                + " sum(case when a.severity = 'LOW' then 1 else 0 end),"
                +
                " sum(case when a.id is null or a.severity is null or a.severity not in ('CRITICAL','HIGH','MEDIUM','LOW') then 1 else 0 end), sum(e.occurrenceCount)";
        TypedQuery<Object[]> query = entityManager.createQuery(select + where, Object[].class);
        parameters.forEach(query::setParameter);
        Object[] row = query.getSingleResult();
        return new DashboardSummary(value(row[0]), value(row[1]), value(row[2]), value(row[3]), value(row[4]),
                value(row[5]), value(row[6]), value(row[7]), value(row[8]), value(row[9]), value(row[10]),
                value(row[10]) - value(row[0]));
    }

    private static long value(Object value) {
        return value == null ? 0L : ((Number) value).longValue();
    }

    private Page<LlErrorLog> filter(Long idProject, Integer status, String environment, String severity,
            Instant fromDate, Instant toDate,
            boolean analyzedOnly, Pageable pageable) {
        StringBuilder where = new StringBuilder(" from LlErrorLog e where 1 = 1");
        Map<String, Object> parameters = new LinkedHashMap<>();
        if (idProject != null) {
            where.append(" and e.idProject = :idProject");
            parameters.put("idProject", idProject);
        }
        if (status != null) {
            where.append(" and e.status = :status");
            parameters.put("status", status);
        }
        if (fromDate != null) {
            where.append(" and coalesce(e.lastOccurredDate, e.occurredDate, e.receivedDate) >= :fromDate");
            parameters.put("fromDate", fromDate);
        }
        if (toDate != null) {
            where.append(" and coalesce(e.lastOccurredDate, e.occurredDate, e.receivedDate) <= :toDate");
            parameters.put("toDate", toDate);
        }

        if (environment != null) {
            where.append(" and e.environment = :environment");
            parameters.put("environment", LlErrorLog.normalizeEnvironment(environment));
        }
        if (severity != null) {
            String classified = LlAiAnalysis.normalizeSeverity(severity);
            if (LlAiAnalysis.SEVERITY_UNKNOWN.equals(classified)) {
                where.append(" and (not exists (select a.id from LlAiAnalysis a where a.idLog = e.id)"
                        +
                        " or exists (select a.id from LlAiAnalysis a where a.idLog = e.id and coalesce(a.severity, 'UNKNOWN') = :severity))");
            } else {
                where.append(
                        " and exists (select a.id from LlAiAnalysis a where a.idLog = e.id and a.severity = :severity)");
            }
            parameters.put("severity", classified);
        }
        if (analyzedOnly) {
            where.append(" and exists (select a.id from LlAiAnalysis a where a.idLog = e.id)");
        }
        TypedQuery<LlErrorLog> query = entityManager.createQuery("select e" + where
                        + " order by coalesce(e.lastOccurredDate, e.occurredDate, e.receivedDate) desc, e.id desc",
                LlErrorLog.class);
        TypedQuery<Long> count = entityManager.createQuery("select count(e)" + where, Long.class);
        parameters.forEach((key, value) -> {
            query.setParameter(key, value);
            count.setParameter(key, value);
        });
        if (pageable.isPaged()) {
            query.setFirstResult(Math.toIntExact(pageable.getOffset()));
            query.setMaxResults(pageable.getPageSize());
        }
        List<LlErrorLog> rows = query.getResultList();
        return new PageImpl<>(rows, pageable, count.getSingleResult());
    }
}
