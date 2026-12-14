package com.loglens.oracle.dao;

import com.loglens.oracle.entity.LlErrorLog;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Truy vấn lọc lỗi; mọi giá trị đầu vào đều truyền bằng bind parameter. */
@Repository
@Transactional(readOnly = true)
public class LlErrorLogDao {
    private final EntityManager entityManager;

    public LlErrorLogDao(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public Page<LlErrorLog> search(Long idProject, Integer status, Instant fromDate, Instant toDate, Pageable pageable) {
        return filter(idProject, status, fromDate, toDate, false, pageable);
    }

    public Page<LlErrorLog> searchAnalyzed(Long idProject, Integer status, Instant fromDate, Instant toDate, Pageable pageable) {
        return filter(idProject, status, fromDate, toDate, true, pageable);
    }

    private Page<LlErrorLog> filter(Long idProject, Integer status, Instant fromDate, Instant toDate,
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
            where.append(" and coalesce(e.occurredDate, e.receivedDate) >= :fromDate");
            parameters.put("fromDate", fromDate);
        }
        if (toDate != null) {
            where.append(" and coalesce(e.occurredDate, e.receivedDate) <= :toDate");
            parameters.put("toDate", toDate);
        }
        if (analyzedOnly) {
            where.append(" and exists (select a.id from LlAiAnalysis a where a.idLog = e.id)");
        }
        TypedQuery<LlErrorLog> query = entityManager.createQuery("select e" + where
                + " order by coalesce(e.occurredDate, e.receivedDate) desc, e.id desc", LlErrorLog.class);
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
