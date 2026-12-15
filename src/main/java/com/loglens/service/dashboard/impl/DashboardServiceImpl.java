package com.loglens.service.dashboard.impl;

import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.DashboardDao;
import com.loglens.oracle.dao.LlErrorLogDao;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.entity.LlProject;
import com.loglens.oracle.repository.LlProjectRepository;
import com.loglens.service.dashboard.DashboardService;
import com.loglens.service.dashboard.model.object.DashboardSummary;
import com.loglens.service.dashboard.model.response.DashboardResponse;
import com.loglens.service.dashboard.model.response.DashboardResponse.PriorityError;
import com.loglens.service.dashboard.model.response.DashboardResponse.ProjectBucket;
import com.loglens.service.dashboard.model.response.DashboardResponse.TimeBucket;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service("dashboardService")
@Log4j2
public class DashboardServiceImpl implements DashboardService {
    private static final long HOUR = 3600000L;

    private static final long DAY = 24 * HOUR;

    private static final long MAX_TO = 253402300799999L;
    private final LlErrorLogDao summaries;
    private final DashboardDao charts;
    private final LlProjectRepository projects;
    private final Clock clock;
    private final ZoneId zone;

    @Autowired
    public DashboardServiceImpl(LlErrorLogDao summaries, DashboardDao charts, LlProjectRepository projects,
            @Value("${loglens.dashboard.time-zone:Asia/Ho_Chi_Minh}") String zone) {
        this(summaries, charts, projects, Clock.systemUTC(), ZoneId.of(zone));
    }

    public DashboardServiceImpl(LlErrorLogDao summaries, DashboardDao charts, LlProjectRepository projects, Clock clock,
            ZoneId zone) {
        this.summaries = summaries;
        this.charts = charts;
        this.projects = projects;
        this.clock = clock;
        this.zone = zone;
    }

    /**
     * Oracle SERIALIZABLE gives all selects one transaction snapshot while ingestion/AI continue writing.
     */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public DashboardResponse get(String project, String environment, Long from, Long to) {
        log.info("LOAD_DASHBOARD from={} to={}", from, to);
        long end = to == null ? clock.millis() : to;
        long start = from == null ? Math.max(0, end - DAY) : from;
        if (start < 0 || end < 0 || start > MAX_TO || end > MAX_TO || start > end || end - start > 366 * DAY)
            throw IngestException.invalid(
                    "Khoảng thời gian tổng quan không hợp lệ; tối đa 366 ngày, dùng epoch milliseconds");
        String code = null, env = null;
        if (project != null && !project.trim().isEmpty()) {
            code = project.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
            if (!code.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}")) throw IngestException.invalid("Mã dự án không hợp lệ");
        }
        if (environment != null && !environment.trim().isEmpty()) try {
            env = LlErrorLog.normalizeEnvironment(environment);
        } catch (IllegalArgumentException invalid) {
            throw IngestException.invalid("environment phải là TEST, STAGING hoặc PRODUCTION");
        }
        Instant fromDate = Instant.ofEpochMilli(start), toDate = Instant.ofEpochMilli(end);
        long duration = end - start;
        int width = duration <= 2 * DAY ? 3600 : duration <= 90 * DAY ? 86400 : 604800;
        String unit = width == 3600 ? "HOUR" : width == 86400 ? "DAY" : "WEEK";
        ZonedDateTime local = fromDate.atZone(zone);
        Instant origin =
                width == 3600 ? local.truncatedTo(ChronoUnit.HOURS).toInstant() : local.toLocalDate().atStartOfDay(zone)
                        .toInstant();
        int buckets = (int) ((end - origin.toEpochMilli()) / (width * 1000L)) + 1;
        Collection<Long> projectId = null;
        boolean unknownProject = false;
        if (code != null) {
            List<LlProject> selected = projects.findByCodeProject(code);
            unknownProject = selected.isEmpty();
            projectId = new ArrayList<>();
            for (LlProject value : selected)
                if (env == null || env.equals(value.getEnvironment())) projectId.add(value.getId());
            unknownProject = projectId.isEmpty();
        }
        DashboardSummary summary = unknownProject ? new DashboardSummary(0, 0, 0, 0, 0, 0, 0, 0, 0,
                0) : summaries.dashboard(projectId, env, fromDate, toDate);
        checkCounts(summary.getTotalErrors(),
                new long[]{summary.getNewErrors(), summary.getInProgressErrors(), summary.getResolvedErrors()});
        checkCounts(summary.getTotalErrors(),
                new long[]{summary.getCriticalErrors(), summary.getHighErrors(), summary.getMediumErrors(), summary.getLowErrors(), summary.getUnclassifiedErrors()});
        if (summary.getTotalOccurrences() < summary.getTotalErrors() ||
                summary.getDuplicateEvents() != summary.getTotalOccurrences() - summary.getTotalErrors())
            throw new DataRetrievalFailureException("DASHBOARD_OCCURRENCE_TOTAL_INCONSISTENT");
        if (summary.getAnalyzedErrors() < 0 || summary.getAnalyzedErrors() > summary.getTotalErrors())
            throw new DataRetrievalFailureException("DASHBOARD_ANALYSIS_TOTAL_INCONSISTENT");
        Map<Integer, Long> counts = unknownProject ? Collections.emptyMap() : charts.trend(projectId, env, fromDate,
                toDate, origin, width);
        List<TimeBucket> trend = new ArrayList<>();
        long trendTotal = 0;
        DateTimeFormatter format = DateTimeFormatter.ofPattern(width == 3600 ? "dd/MM HH:mm" : "dd/MM/yy")
                .withZone(zone);
        for (int n = 0; n < buckets; n++) {
            long count = counts.getOrDefault(n, 0L);
            trendTotal += count;
            trend.add(new TimeBucket(format.format(origin.plusSeconds((long) n * width)), count));
        }
        if (counts.size() > buckets || trendTotal != summary.getTotalErrors())
            throw new DataRetrievalFailureException("DASHBOARD_AGGREGATES_INCONSISTENT");
        List<ProjectBucket> byProject = unknownProject ? Collections.emptyList() : charts.byProject(projectId, env,
                fromDate, toDate, summary.getTotalErrors());
        checkCounts(summary.getTotalErrors(), byProject.stream().mapToLong(ProjectBucket::getCount).toArray());
        List<PriorityError> priority = unknownProject ? Collections.emptyList() : charts.priority(projectId, env,
                fromDate, toDate);
        long priorityTotal = unknownProject ? 0 : charts.priorityTotal(projectId, env, fromDate, toDate);
        return new DashboardResponse(summary, trend, byProject, priority, start, end, clock.millis(), zone.getId(),
                unit, priorityTotal);
    }

    private static void checkCounts(long total, long[] counts) {
        if (total < 0) throw new DataRetrievalFailureException("DASHBOARD_NEGATIVE_TOTAL");
        long remaining = total;
        for (long count : counts) {
            if (count < 0 || count > remaining)
                throw new DataRetrievalFailureException("DASHBOARD_AGGREGATES_INCONSISTENT");
            remaining -= count;
        }
        if (remaining != 0)
            throw new DataRetrievalFailureException("DASHBOARD_AGGREGATES_INCONSISTENT");
    }
}
