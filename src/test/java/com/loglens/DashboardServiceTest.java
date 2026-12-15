package com.loglens;

import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.DashboardDao;
import com.loglens.oracle.dao.LlErrorLogDao;
import com.loglens.oracle.entity.LlProject;
import com.loglens.oracle.repository.LlProjectRepository;
import com.loglens.service.dashboard.DashboardService;
import com.loglens.service.dashboard.impl.DashboardServiceImpl;
import com.loglens.service.dashboard.model.object.DashboardSummary;
import com.loglens.service.dashboard.model.response.DashboardResponse;
import com.loglens.service.dashboard.model.response.DashboardResponse.ProjectBucket;
import com.loglens.service.dashboard.model.response.DashboardResponse.TimeBucket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataRetrievalFailureException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Doubles only: no database or application context.
 */
class DashboardServiceTest {
    private final LlErrorLogDao summaries = mock(LlErrorLogDao.class);
    private final DashboardDao charts = mock(DashboardDao.class);
    private final LlProjectRepository projects = mock(LlProjectRepository.class);
    private final Instant now = Instant.parse("2026-12-14T03:30:00Z");
    private final DashboardService service = new DashboardServiceImpl(summaries, charts, projects,
            Clock.fixed(now, ZoneOffset.UTC), ZoneId.of("Asia/Ho_Chi_Minh"));

    @BeforeEach
    void setup() {
        when(summaries.dashboard(any(), any(), any(), any())).thenReturn(
                new DashboardSummary(0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
        when(charts.trend(any(), any(), any(), any(), any(), anyInt())).thenReturn(Collections.emptyMap());
        when(charts.byProject(any(), any(), any(), any(), anyLong())).thenReturn(Collections.emptyList());
        when(charts.priority(any(), any(), any(), any())).thenReturn(Collections.emptyList());
    }

    @Test
    void defaultsToLast24HoursAndVietnameseTimeLabels() {
        DashboardResponse response = service.get(null, null, null, null);
        assertThat(response.getFrom()).isEqualTo(now.minusSeconds(86400).toEpochMilli());
        assertThat(response.getTo()).isEqualTo(now.toEpochMilli());
        assertThat(response.getBucketUnit()).isEqualTo("HOUR");
        assertThat(response.getTimeZone()).isEqualTo("Asia/Ho_Chi_Minh");
        assertThat(response.getTrend()).hasSize(25);
        assertThat(response.getTrend().get(0).getLabel()).isEqualTo("13/12 10:00");
        assertThat(response.getTrend()).allSatisfy(b -> assertThat(b.getCount()).isZero());
        assertThat(response.getPriority()).isEmpty();
        verifyNoInteractions(projects);
    }

    @Test
    void appliesOneFilterToSummaryTrendProjectAndUrgentLists() {
        LlProject project = new LlProject();
        project.setId(10L);
        when(projects.findByCodeProject("HRM")).thenReturn(Optional.of(project));
        when(summaries.dashboard(any(), any(), any(), any())).thenReturn(
                new DashboardSummary(4, 3, 2, 1, 1, 1, 1, 0, 1, 1));
        Map<Integer, Long> buckets = new HashMap<>();
        buckets.put(0, 3L);
        buckets.put(24, 1L);
        when(charts.trend(any(), any(), any(), any(), any(), anyInt())).thenReturn(buckets);
        when(charts.byProject(any(), any(), any(), any(), anyLong())).thenReturn(
                Collections.singletonList(new ProjectBucket("HRM", 4)));
        Instant start = Instant.parse("2026-12-13T00:00:00Z"), end = start.plusSeconds(86400);
        DashboardResponse response = service.get(" hrm ", "pro", start.toEpochMilli(), end.toEpochMilli());
        verify(summaries).dashboard(10L, "PRODUCTION", start, end);
        verify(charts).trend(10L, "PRODUCTION", start, end, start, 3600);
        verify(charts).byProject(10L, "PRODUCTION", start, end, 4L);
        verify(charts).priority(10L, "PRODUCTION", start, end);
        assertThat(response.getTrend().stream().mapToLong(TimeBucket::getCount).sum()).isEqualTo(4);
        assertThat(response.getTrend().get(1).getCount()).isZero();
        assertThat(response.getTrend().get(24).getCount()).isEqualTo(1);
        assertThat(response.getSummary().getUnclassifiedErrors()).isEqualTo(1);
    }

    @Test
    void chartBucketsStayBoundedFor7Days30DaysAndAYear() {
        for (int days : new int[]{7, 30, 366}) {
            DashboardResponse response = service.get(null, "test", now.minusSeconds(days * 86400L).toEpochMilli(),
                    now.toEpochMilli());
            assertThat(response.getTrend().size()).isBetween(1, 100);
            assertThat(response.getBucketUnit()).isEqualTo(days == 366 ? "WEEK" : "DAY");
        }
    }

    @Test
    void exactSameTimeProducesOneBucket() {
        assertThat(service.get(null, null, now.toEpochMilli(), now.toEpochMilli()).getTrend()).hasSize(1);
    }

    @Test
    void unknownProjectDoesNotQueryUnrelatedLogs() {
        when(projects.findByCodeProject("NEW_PROJECT")).thenReturn(Optional.empty());
        DashboardResponse response = service.get("NEW_PROJECT", null, null, null);
        assertThat(response.getSummary().getTotalErrors()).isZero();
        assertThat(response.getByProject()).isEmpty();
        assertThat(response.getPriority()).isEmpty();
        verifyNoInteractions(summaries, charts);
    }

    @Test
    void invalidFiltersAreRejectedBeforeDatabaseCalls() {
        assertThatThrownBy(() -> service.get(null, null, 10L, 9L)).isInstanceOf(IngestException.class);
        assertThatThrownBy(() -> service.get(null, null, -1L, 0L)).isInstanceOf(IngestException.class);
        assertThatThrownBy(() -> service.get(null, null, 0L, 367L * 86400000)).isInstanceOf(IngestException.class);
        assertThatThrownBy(() -> service.get(null, null, Long.MAX_VALUE, Long.MAX_VALUE)).isInstanceOf(
                IngestException.class);
        assertThatThrownBy(() -> service.get(null, "OTHER", null, null)).isInstanceOf(IngestException.class);
        assertThatThrownBy(() -> service.get("HRM' OR 1=1", null, null, null)).isInstanceOf(IngestException.class);
        verifyNoInteractions(projects, summaries, charts);
    }

    @Test
    void inconsistentTrendDoesNotReturnFakeStatistics() {
        when(summaries.dashboard(any(), any(), any(), any())).thenReturn(
                new DashboardSummary(1, 0, 1, 0, 0, 0, 0, 0, 0, 1));
        assertThatThrownBy(() -> service.get(null, null, null, null)).isInstanceOf(DataRetrievalFailureException.class);
    }

    @Test
    void inconsistentStatusTotalsAreRejected() {
        when(summaries.dashboard(any(), any(), any(), any())).thenReturn(
                new DashboardSummary(4, 0, 5, 0, 0, 0, 0, 0, 0, 4));
        assertThatThrownBy(() -> service.get(null, null, null, null)).isInstanceOf(DataRetrievalFailureException.class);
        verify(charts, never()).trend(any(), any(), any(), any(), any(), anyInt());
    }

    @Test
    void inconsistentProjectCountsAreRejected() {
        when(charts.byProject(any(), any(), any(), any(), anyLong())).thenReturn(
                Collections.singletonList(new ProjectBucket("HRM", 1)));
        assertThatThrownBy(() -> service.get(null, null, null, null)).isInstanceOf(DataRetrievalFailureException.class);
    }
}
