package com.loglens.oracle.repository;

import com.loglens.oracle.dao.LlErrorLogDao;
import com.loglens.oracle.entity.LlAiAnalysis;
import com.loglens.oracle.entity.LlAnalysisJob;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.entity.LlNotification;
import com.loglens.oracle.entity.LlProject;
import com.loglens.service.dashboard.model.object.DashboardSummary;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.OptimisticLockException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.Collections;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(LlErrorLogDao.class)
@DataJpaTest(showSql = false)
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class RepositoryIntegrationTest {
    @Autowired
    private LlErrorLogDao errorLogDao;
    @Autowired
    private LlProjectRepository projects;
    @Autowired
    private LlDeveloperRepository developers;
    @Autowired
    private LlErrorLogRepository errors;
    @Autowired
    private LlAnalysisJobRepository jobs;
    @Autowired
    private LlAiAnalysisRepository analyses;
    @Autowired
    private LlNotificationRepository notifications;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void allSixRepositoriesRoundTripDefaultsSequencesAndLongVietnameseClobs() {
        LlProject project = project();
        LlDeveloper dev = developer();
        String stack = String.join("", Collections.nCopies(1000, "Lỗi xử lý nhân viên; "));
        LlErrorLog log = log(project, "round-trip", null, null);
        log.setLogException(stack);
        log.setIdCodeAuthor(dev.getId());
        errors.saveAndFlush(log);
        LlAnalysisJob job = job(log);
        LlAiAnalysis analysis = analysis(log, stack);
        LlNotification notification = notification(log, dev);
        entityManager.flush();
        entityManager.clear();

        assertThat(projects.findByCodeProject(project.getCodeProject())).isPresent();
        assertThat(developers.findByUsernameAndStatus(dev.getUsername(), 1)).isPresent();
        LlErrorLog stored = errors.findByIdProjectAndCodeEvent(project.getId(), "round-trip").get();
        assertThat(stored.getId()).isPositive();
        assertThat(stored.getLogException()).isEqualTo(stack);
        assertThat(stored.getStatus()).isEqualTo(1);
        assertThat(stored.getEnvironment()).isEqualTo("TEST");
        assertThat(stored.getVersionNo()).isEqualTo(1L);
        assertThat(stored.getModifiedEpochMs()).isPositive();
        assertThat(stored.getCreatedDate()).isBetween(Instant.now().minusSeconds(30), Instant.now().plusSeconds(1));
        assertThat(jobs.findByIdLog(log.getId()).get().getId()).isEqualTo(job.getId());
        assertThat(jobs.findReady(Instant.now().plusSeconds(1), PageRequest.of(0, 10)).getContent())
                .extracting(LlAnalysisJob::getId).contains(job.getId());
        assertThat(jobs.findByIdForUpdate(job.getId())).isPresent();
        assertThat(analyses.findByIdLog(log.getId()).get().getSummary()).isEqualTo(stack);
        assertThat(analysis.getId()).isPositive();
        assertThat(notifications.findByIdAndIdDeveloper(notification.getId(), dev.getId())).isPresent();
        assertThat(notifications.findPendingPush(Instant.now().plusSeconds(1), 5, PageRequest.of(0, 10)).getContent())
                .extracting(LlNotification::getId).contains(notification.getId());
    }

    @Test
    void duplicateEventWithinProjectIsRejected() {
        LlProject project = project();
        errors.saveAndFlush(log(project, "same-source-event", null, null));
        assertThatThrownBy(() -> errors.saveAndFlush(log(project, "same-source-event", null, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void listFiltersUseInclusiveSourceTimeReceivedFallbackAndAnalyzedSubset() {
        LlProject project = project();
        LlProject other = project();
        Instant from = Instant.parse("2026-12-10T00:00:00Z");
        Instant to = from.plusSeconds(3600);
        LlErrorLog first = errors.saveAndFlush(log(project, "at-from", from, to.plusSeconds(100)));
        LlErrorLog second = errors.saveAndFlush(log(project, "at-to", null, to));
        errors.saveAndFlush(log(project, "source-before-window", from.minusSeconds(1), from));
        errors.saveAndFlush(log(other, "other-project", from, from));
        job(second);
        analysis(second, "Đã phân tích");
        entityManager.flush();
        entityManager.clear();

        Page<LlErrorLog> page = errorLogDao.search(project.getId(), 1, from, to, PageRequest.of(0, 1));
        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(LlErrorLog::getId).containsExactly(second.getId());
        assertThat(errorLogDao.search(project.getId(), 1, from, to, PageRequest.of(1, 1)).getContent())
                .extracting(LlErrorLog::getId).containsExactly(first.getId());
        assertThat(errorLogDao.searchAnalyzed(project.getId(), null, from, to, PageRequest.of(0, 1)).getContent())
                .extracting(LlErrorLog::getId).containsExactly(second.getId());
        assertThat(errorLogDao.search(project.getId(), 2, null, null, PageRequest.of(0, 10))).isEmpty();
    }

    @Test
    void notificationReadIsScopedToRecipientAndPreservesOriginalReadTime() {
        LlDeveloper owner = developer();
        LlDeveloper other = developer();
        LlNotification notification = notification(errors.saveAndFlush(log(project(), "read", null, null)), owner);
        entityManager.flush();
        Instant firstRead = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        assertThat(notifications.countByIdDeveloperAndReadDateIsNull(owner.getId())).isEqualTo(1);
        assertThat(notifications.markAsRead(notification.getId(), other.getId(), firstRead)).isZero();
        assertThat(notifications.markAsRead(notification.getId(), owner.getId(), firstRead)).isEqualTo(1);
        assertThat(notifications.markAsRead(notification.getId(), owner.getId(), firstRead.plusSeconds(10))).isEqualTo(
                1);
        assertThat(notifications.findById(notification.getId()).get().getReadDate()).isEqualTo(firstRead);
        assertThat(notifications.countByIdDeveloperAndReadDateIsNull(owner.getId())).isZero();
    }

    @Test
    void timestampIsStoredAsUtcEvenWithBangkokJvmTimezone() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Bangkok"));
            Instant expected = Instant.parse("2026-12-11T02:00:00.123456Z");
            LlErrorLog log = errors.saveAndFlush(log(project(), "timezone", expected, expected));
            Instant raw = jdbc.queryForObject("SELECT OCCURRED_DATE FROM LL_ERROR_LOG WHERE ID = ?",
                    (rs, row) -> rs.getTimestamp(1, Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant(),
                    log.getId());
            assertThat(raw).isEqualTo(expected);
            entityManager.clear();
            assertThat(errors.findById(log.getId()).get().getOccurredDate()).isEqualTo(expected);
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void staleUpdateIsRejectedAndSyncVersionAlwaysIncreases() {
        LlProject project = project();
        LlErrorLog original = log(project, "version-conflict", null, null);
        long futureEpoch = Instant.now().plusSeconds(86400).toEpochMilli();
        original.setModifiedEpochMs(futureEpoch);
        errors.saveAndFlush(original);
        EntityManager first = entityManagerFactory.createEntityManager();
        EntityManager second = entityManagerFactory.createEntityManager();
        try {
            first.getTransaction().begin();
            second.getTransaction().begin();
            LlErrorLog a = first.find(LlErrorLog.class, original.getId());
            LlErrorLog b = second.find(LlErrorLog.class, original.getId());
            a.setNameFunction("Cập nhật thứ nhất");
            first.getTransaction().commit();
            b.setNameFunction("Cập nhật đã cũ");
            assertThatThrownBy(second::flush).isInstanceOf(OptimisticLockException.class);
            second.getTransaction().rollback();
            LlErrorLog stored = errors.findById(original.getId()).get();
            assertThat(stored.getVersionNo()).isEqualTo(2L);
            assertThat(stored.getModifiedEpochMs()).isEqualTo(futureEpoch + 1);
            assertThat(stored.getNameFunction()).isEqualTo("Cập nhật thứ nhất");
        } finally {
            if (first.getTransaction().isActive()) first.getTransaction().rollback();
            if (second.getTransaction().isActive()) second.getTransaction().rollback();
            first.close();
            second.close();
            errors.deleteById(original.getId());
            projects.deleteById(project.getId());
        }
    }

    @Test
    void developerAcceptsThenCompletesTheSameErrorWithANote() {
        LlDeveloper developer = developer();
        LlErrorLog log = errors.saveAndFlush(log(project(), "accept-and-complete", null, null));
        assertThat(log.getStatus()).isEqualTo(LlErrorLog.STATUS_NEW);
        assertThat(log.getIdAssignedDeveloper()).isNull();
        assertThat(log.getResolvedDate()).isNull();

        // ID của tài khoản xác thực khi Dev bấm Tiếp nhận.
        log.setIdAssignedDeveloper(developer.getId());
        log.setStatus(LlErrorLog.STATUS_IN_PROGRESS);
        log.setNoteResolution("Đang kiểm tra exception");
        errors.saveAndFlush(log);
        entityManager.clear();
        log = errors.findById(log.getId()).get();
        assertThat(log.getIdAssignedDeveloper()).isEqualTo(developer.getId());
        assertThat(log.getStatus()).isEqualTo(LlErrorLog.STATUS_IN_PROGRESS);
        assertThat(log.getResolvedDate()).isNull();

        Instant completed = Instant.now().truncatedTo(ChronoUnit.MICROS);
        log.setNoteResolution("Đã bổ sung kiểm tra null và kiểm thử lại chức năng");
        log.setStatus(LlErrorLog.STATUS_RESOLVED);
        log.setResolvedDate(completed);
        errors.saveAndFlush(log);
        entityManager.clear();
        LlErrorLog stored = errors.findById(log.getId()).get();
        assertThat(stored.getIdAssignedDeveloper()).isEqualTo(developer.getId());
        assertThat(stored.getStatus()).isEqualTo(LlErrorLog.STATUS_RESOLVED);
        assertThat(stored.getResolvedDate()).isEqualTo(completed);
        assertThat(stored.getNoteResolution()).isEqualTo("Đã bổ sung kiểm tra null và kiểm thử lại chức năng");
        assertThat(stored.getVersionNo()).isEqualTo(3L);
    }

    @Test
    void dashboardFiltersOneProjectAcrossEnvironmentsAndCountsUnknownWithoutInventingSeverity() {
        LlProject project = project();
        LlDeveloper dev = developer();
        Instant from = Instant.parse("2026-12-14T00:00:00Z");
        Instant to = from.plusSeconds(3600);
        LlErrorLog critical = classified(project, "critical-prod", "PROD", "CRITICAL", from);
        critical.setStatus(LlErrorLog.STATUS_IN_PROGRESS);
        critical.setIdAssignedDeveloper(dev.getId());
        errors.saveAndFlush(critical);
        LlErrorLog high = classified(project, "high-prod", "PRODUCTION", "HIGH", to);
        high.setStatus(LlErrorLog.STATUS_RESOLVED);
        high.setIdAssignedDeveloper(dev.getId());
        high.setResolvedDate(to);
        errors.saveAndFlush(high);
        classified(project, "medium-prod", "PRODUCTION", "MEDIUM", from);
        classified(project, "low-prod", "PRODUCTION", "LOW", from);
        classified(project, "unknown-prod", "PRODUCTION", "UNKNOWN", from);
        LlErrorLog pending = log(project, "pending-prod", null, from);
        pending.setEnvironment("PRODUCTION");
        errors.saveAndFlush(pending);
        classified(project, "staging", "STAGING", "MEDIUM", from);
        classified(project, "test", "TEST", "LOW", from);
        classified(project, "outside-window", "PRODUCTION", "CRITICAL", from.minusSeconds(1));
        classified(project(), "other-project", "PRODUCTION", "CRITICAL", from);
        entityManager.clear();

        DashboardSummary summary = errorLogDao.dashboard(project.getId(), "prod", from, to);
        assertThat(summary.getTotalErrors()).isEqualTo(6);
        assertThat(summary.getAnalyzedErrors()).isEqualTo(5);
        assertThat(summary.getNewErrors()).isEqualTo(4);
        assertThat(summary.getInProgressErrors()).isEqualTo(1);
        assertThat(summary.getResolvedErrors()).isEqualTo(1);
        assertThat(summary.getCriticalErrors()).isEqualTo(1);
        assertThat(summary.getHighErrors()).isEqualTo(1);
        assertThat(summary.getMediumErrors()).isEqualTo(1);
        assertThat(summary.getLowErrors()).isEqualTo(1);
        assertThat(summary.getUnclassifiedErrors()).isEqualTo(2);
        assertThat(errorLogDao.dashboard(project.getId(), null, from, to).getTotalErrors()).isEqualTo(8);
        assertThat(errorLogDao.dashboard(project.getId(), "STAGING", from, to).getTotalErrors()).isEqualTo(1);
        assertThat(errorLogDao.dashboard(project.getId(), "TEST", from, to).getTotalErrors()).isEqualTo(1);
        assertThat(errorLogDao.dashboard(project().getId(), null, null, null).getTotalErrors()).isZero();
        assertThat(
                errorLogDao.search(project.getId(), null, "PRO", "HIGH", from, to, PageRequest.of(0, 1)).getContent())
                .extracting(LlErrorLog::getId).containsExactly(high.getId());
        assertThat(errorLogDao.search(project.getId(), null, "PRODUCTION", "UNKNOWN", from, to, PageRequest.of(0, 1))
                .getTotalElements()).isEqualTo(2);
        assertThat(errorLogDao.searchAnalyzed(project.getId(), null, "PRODUCTION", "UNKNOWN", from, to,
                PageRequest.of(0, 1)).getTotalElements()).isEqualTo(1);
        LlAiAnalysis result = analyses.findByIdLog(critical.getId()).get();
        assertThat(result.getSeverityReason()).isEqualTo("Đánh giá dựa trên ảnh hưởng ghi trong log");
    }

    @Test
    void classificationNormalizesValuesAndRejectsUnsupportedTypes() {
        LlErrorLog log = new LlErrorLog();
        assertThat(log.getEnvironment()).isEqualTo("TEST");
        log.setEnvironment(" staging ");
        assertThat(log.getEnvironment()).isEqualTo("STAGING");
        log.setEnvironment("prod");
        assertThat(log.getEnvironment()).isEqualTo("PRODUCTION");
        assertThatThrownBy(() -> log.setEnvironment("DEVELOPMENT")).isInstanceOf(IllegalArgumentException.class);
        LlAiAnalysis result = new LlAiAnalysis();
        assertThat(result.getSeverity()).isEqualTo("UNKNOWN");
        result.setSeverity(" critical ");
        assertThat(result.getSeverity()).isEqualTo("CRITICAL");
        result.setSeverity(null);
        assertThat(result.getSeverity()).isEqualTo("UNKNOWN");
        assertThatThrownBy(() -> result.setSeverity("INVALID")).isInstanceOf(IllegalArgumentException.class);
    }

    private LlErrorLog classified(LlProject project, String code, String environment, String severity,
            Instant occurred) {
        LlErrorLog value = log(project, code, occurred, occurred);
        value.setEnvironment(environment);
        errors.saveAndFlush(value);
        job(value);
        LlAiAnalysis analysis = analysis(value, "Lỗi " + severity);
        analysis.setSeverity(severity);
        analysis.setSeverityReason("Đánh giá dựa trên ảnh hưởng ghi trong log");
        analyses.saveAndFlush(analysis);
        return value;
    }

    private LlProject project() {
        LlProject value = new LlProject();
        value.setCodeProject("TEST_" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT));
        value.setNameProject("Dự án kiểm thử");
        return projects.saveAndFlush(value);
    }

    private LlDeveloper developer() {
        String unique = UUID.randomUUID().toString();
        LlDeveloper value = new LlDeveloper();
        value.setCodeDeveloper("TEST_" + unique);
        value.setUsername("test_" + unique);
        value.setPasswordHash("test-only-encoded-password");
        value.setNameDeveloper("Dev kiểm thử");
        return developers.saveAndFlush(value);
    }

    private LlErrorLog log(LlProject project, String code, Instant occurred, Instant received) {
        LlErrorLog value = new LlErrorLog();
        value.setIdProject(project.getId());
        value.setCodeEvent(code);
        value.setLogException("java.lang.NullPointerException: Lỗi minh họa");
        value.setKeyHash(String.join("", Collections.nCopies(64, "a")));
        value.setOccurredDate(occurred);
        value.setReceivedDate(received);
        return value;
    }

    private LlAnalysisJob job(LlErrorLog log) {
        LlAnalysisJob value = new LlAnalysisJob();
        value.setIdLog(log.getId());
        return jobs.saveAndFlush(value);
    }

    private LlAiAnalysis analysis(LlErrorLog log, String summary) {
        LlAiAnalysis value = new LlAiAnalysis();
        value.setIdLog(log.getId());
        value.setSummary(summary);
        value.setSuspectedCause("Đối tượng chưa được khởi tạo");
        value.setSuggestedFix("Kiểm tra dữ liệu đầu vào");
        value.setDurationMs(10L);
        return analyses.saveAndFlush(value);
    }

    private LlNotification notification(LlErrorLog log, LlDeveloper developer) {
        LlNotification value = new LlNotification();
        value.setIdLog(log.getId());
        value.setIdDeveloper(developer.getId());
        value.setKeyDedupe("test:" + UUID.randomUUID());
        value.setTitle("Có lỗi mới");
        value.setContent("Bấm để xem chẩn đoán");
        return notifications.saveAndFlush(value);
    }
}
