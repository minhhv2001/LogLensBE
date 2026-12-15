package com.loglens;

import com.loglens.oracle.dao.DashboardDao;
import com.loglens.oracle.dao.LlErrorLogDao;
import com.loglens.service.dashboard.model.object.DashboardSummary;
import com.loglens.service.dashboard.model.response.DashboardResponse.PriorityError;
import com.loglens.service.dashboard.model.response.DashboardResponse.ProjectBucket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;

import javax.persistence.EntityManager;
import javax.persistence.Query;
import javax.persistence.TemporalType;
import javax.persistence.TypedQuery;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Query contract tests only; no SQL is executed.
 */
class DashboardDaoTest {
    private final EntityManager em = mock(EntityManager.class);
    private final TypedQuery<Object[]> typed = mock(TypedQuery.class, RETURNS_SELF);
    private final Query nativeQuery = mock(Query.class, RETURNS_SELF);
    private final DashboardDao dao = new DashboardDao(em);
    private final Instant from = Instant.parse("2026-12-14T00:00:00Z");

    private final Instant to = from.plusSeconds(86400);

    @BeforeEach
    void setup() {
        when(em.createQuery(anyString(), eq(Object[].class))).thenReturn(typed);
        when(em.createNativeQuery(anyString())).thenReturn(nativeQuery);
        when(typed.getResultList()).thenReturn(Collections.emptyList());
        when(nativeQuery.getResultList()).thenReturn(Collections.emptyList());
    }

    @Test
    void trendUsesOracleAggregateBindParametersAndNoClobReads() {
        when(nativeQuery.getResultList()).thenReturn(
                Collections.singletonList(new Object[]{BigDecimal.ZERO, BigDecimal.valueOf(7)}));
        assertThat(dao.trend(10L, "PRODUCTION", from, to, from, 3600)).containsEntry(0, 7L);
        verify(nativeQuery).setParameter("fromDate", Timestamp.from(from), TemporalType.TIMESTAMP);
        verify(nativeQuery).setParameter("toDate", Timestamp.from(to), TemporalType.TIMESTAMP);
        verify(nativeQuery).setParameter("bucketOrigin", Timestamp.from(from), TemporalType.TIMESTAMP);
        verify(nativeQuery).setParameter("bucketSeconds", 3600);
        verify(nativeQuery).setParameter("projectId", 10L);
        verify(nativeQuery).setParameter("environment", "PRODUCTION");
        verify(em).createNativeQuery(
                argThat(sql -> sql.contains("IS_SIMULATED=0") && sql.contains("group by") && sql.contains("round(") &&
                        !sql.contains("LOG_EXCEPTION") && !sql.contains("PRODUCTION")));
    }

    @Test
    void projectChartCapsAt100AndPreservesCounts() {
        List<Object[]> rows = new ArrayList<>();
        for (long n = 0; n < 99; n++) rows.add(new Object[]{n, "PROJECT_" + n, 1L});
        when(typed.getResultList()).thenReturn(rows);
        List<ProjectBucket> result = dao.byProject(null, null, from, to, 101);
        assertThat(result).hasSize(100);
        assertThat(result.get(99).getProject()).isEqualTo("Khác");
        assertThat(result.get(99).getCount()).isEqualTo(2);
        assertThat(result.stream().mapToLong(ProjectBucket::getCount).sum()).isEqualTo(101);
        verify(typed).setMaxResults(99);
    }

    @Test
    void orphanedProjectCountsAreKept() {
        when(typed.getResultList()).thenReturn(Collections.singletonList(new Object[]{42L, null, 3L}));
        List<ProjectBucket> result = dao.byProject(null, null, from, to, 3);
        assertThat(result.get(0).getProject()).isEqualTo("Dự án #42");
        assertThat(result.get(0).getCount()).isEqualTo(3);
    }

    @Test
    void missingProjectCountsAreNotInvented() {
        assertThatThrownBy(() -> dao.byProject(null, null, from, to, 1)).isInstanceOf(
                DataRetrievalFailureException.class);
    }

    @Test
    void priorityOnlyContainsUrgentUnresolvedAiErrors() {
        when(typed.getResultList()).thenReturn(Collections.singletonList(
                new Object[]{25L, "HRM", "PRODUCTION", "Không lưu được hồ sơ", "CRITICAL", 2, from, "Dev xử lý", "com.hrm.Employee", "save", "Employee.java", 128L}));
        List<PriorityError> result = dao.priority(10L, "PRODUCTION", from, to);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getId()).isEqualTo("25");
        assertThat(result.get(0).getStatus()).isEqualTo("IN_PROGRESS");
        assertThat(result.get(0).getLineNumber()).isEqualTo(128);
        verify(typed).setMaxResults(5);
        verify(em).createQuery(argThat(sql -> sql.contains("e.status in (1,2)") && sql.contains("a.engine='AI'") &&
                        sql.contains("a.severity in ('CRITICAL','HIGH')") && sql.contains("e.isSimulated=0") &&
                        sql.contains("when e.environment='PRODUCTION' then 0") && !sql.contains("e.logException")),
                eq(Object[].class));
    }

    @Test
    void summaryUsesRealLogFilterAndConvertsNullSumsToZero() {
        when(typed.getSingleResult()).thenReturn(
                new Object[]{0L, null, null, null, null, null, null, null, null, null});
        DashboardSummary result = new LlErrorLogDao(em).dashboard(10L, "pro", from, to);
        assertThat(result.getTotalErrors()).isZero();
        assertThat(result.getUnclassifiedErrors()).isZero();
        verify(typed).setParameter("idProject", 10L);
        verify(typed).setParameter("environment", "PRODUCTION");
        verify(typed).setParameter("fromDate", from);
        verify(typed).setParameter("toDate", to);
        verify(em).createQuery(argThat(sql -> sql.contains("e.isSimulated = 0") &&
                sql.contains("a.severity not in ('CRITICAL','HIGH','MEDIUM','LOW')")), eq(Object[].class));
    }
}
