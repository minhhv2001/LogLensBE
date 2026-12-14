package com.loglens.repository;

import com.loglens.entity.AiAnalysisEntity;
import com.loglens.entity.AnalysisJobEntity;
import com.loglens.entity.DeveloperEntity;
import com.loglens.entity.ErrorLogEntity;
import com.loglens.entity.NotificationEntity;
import com.loglens.entity.ProjectEntity;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.Collections;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;
import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.OptimisticLockException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(showSql = false)
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class RepositoryIntegrationTest {
    @Autowired private ProjectRepository projects;
    @Autowired private DeveloperRepository developers;
    @Autowired private ErrorLogRepository errors;
    @Autowired private AnalysisJobRepository jobs;
    @Autowired private AiAnalysisRepository analyses;
    @Autowired private NotificationRepository notifications;
    @Autowired private EntityManager entityManager;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void allSixRepositoriesRoundTripDefaultsSequencesAndLongVietnameseClobs() {
        ProjectEntity project = project();
        DeveloperEntity dev = developer();
        String stack = String.join("", Collections.nCopies(1000, "Lỗi xử lý nhân viên; "));
        ErrorLogEntity log = log(project, "round-trip", null, null);
        log.setLogException(stack);
        log.setIdCodeAuthor(dev.getId());
        log.setIdAssignedDeveloper(dev.getId());
        errors.saveAndFlush(log);
        AnalysisJobEntity job = job(log);
        AiAnalysisEntity analysis = analysis(log, stack);
        NotificationEntity notification = notification(log, dev);
        entityManager.flush();
        entityManager.clear();

        assertThat(projects.findByCodeProject(project.getCodeProject())).isPresent();
        assertThat(developers.findByUsernameAndStatus(dev.getUsername(), 1)).isPresent();
        ErrorLogEntity stored = errors.findByIdProjectAndCodeEvent(project.getId(), "round-trip").get();
        assertThat(stored.getId()).isPositive();
        assertThat(stored.getLogException()).isEqualTo(stack);
        assertThat(stored.getStatus()).isEqualTo(1);
        assertThat(stored.getEnvironment()).isEqualTo("TEST");
        assertThat(stored.getVersionNo()).isEqualTo(1L);
        assertThat(stored.getModifiedEpochMs()).isPositive();
        assertThat(stored.getCreatedDate()).isBetween(Instant.now().minusSeconds(30), Instant.now().plusSeconds(1));
        assertThat(jobs.findByIdLog(log.getId()).get().getId()).isEqualTo(job.getId());
        assertThat(jobs.findReady(Instant.now().plusSeconds(1), PageRequest.of(0, 10)).getContent())
                .extracting(AnalysisJobEntity::getId).contains(job.getId());
        assertThat(jobs.findByIdForUpdate(job.getId())).isPresent();
        assertThat(analyses.findByIdLog(log.getId()).get().getSummary()).isEqualTo(stack);
        assertThat(analysis.getId()).isPositive();
        assertThat(notifications.findByIdAndIdDeveloper(notification.getId(), dev.getId())).isPresent();
        assertThat(notifications.findPendingPush(Instant.now().plusSeconds(1), 5, PageRequest.of(0, 10)).getContent())
                .extracting(NotificationEntity::getId).contains(notification.getId());
    }

    @Test
    void duplicateEventWithinProjectIsRejected() {
        ProjectEntity project = project();
        errors.saveAndFlush(log(project, "same-source-event", null, null));
        assertThatThrownBy(() -> errors.saveAndFlush(log(project, "same-source-event", null, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void listFiltersUseInclusiveSourceTimeReceivedFallbackAndAnalyzedSubset() {
        ProjectEntity project = project();
        ProjectEntity other = project();
        Instant from = Instant.parse("2026-12-10T00:00:00Z");
        Instant to = from.plusSeconds(3600);
        ErrorLogEntity first = errors.saveAndFlush(log(project, "at-from", from, to.plusSeconds(100)));
        ErrorLogEntity second = errors.saveAndFlush(log(project, "at-to", null, to));
        errors.saveAndFlush(log(project, "source-before-window", from.minusSeconds(1), from));
        errors.saveAndFlush(log(other, "other-project", from, from));
        job(second);
        analysis(second, "Đã phân tích");
        entityManager.flush();
        entityManager.clear();

        Page<ErrorLogEntity> page = errors.search(project.getId(), 1, from, to, PageRequest.of(0, 1));
        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(ErrorLogEntity::getId).containsExactly(second.getId());
        assertThat(errors.search(project.getId(), 1, from, to, PageRequest.of(1, 1)).getContent())
                .extracting(ErrorLogEntity::getId).containsExactly(first.getId());
        assertThat(errors.searchAnalyzed(project.getId(), null, from, to, PageRequest.of(0, 1)).getContent())
                .extracting(ErrorLogEntity::getId).containsExactly(second.getId());
        assertThat(errors.search(project.getId(), 2, null, null, PageRequest.of(0, 10))).isEmpty();
    }

    @Test
    void notificationReadIsScopedToRecipientAndPreservesOriginalReadTime() {
        DeveloperEntity owner = developer();
        DeveloperEntity other = developer();
        NotificationEntity notification = notification(errors.saveAndFlush(log(project(), "read", null, null)), owner);
        entityManager.flush();
        Instant firstRead = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        assertThat(notifications.countByIdDeveloperAndReadDateIsNull(owner.getId())).isEqualTo(1);
        assertThat(notifications.markAsRead(notification.getId(), other.getId(), firstRead)).isZero();
        assertThat(notifications.markAsRead(notification.getId(), owner.getId(), firstRead)).isEqualTo(1);
        assertThat(notifications.markAsRead(notification.getId(), owner.getId(), firstRead.plusSeconds(10))).isEqualTo(1);
        assertThat(notifications.findById(notification.getId()).get().getReadDate()).isEqualTo(firstRead);
        assertThat(notifications.countByIdDeveloperAndReadDateIsNull(owner.getId())).isZero();
    }

    @Test
    void timestampIsStoredAsUtcEvenWithBangkokJvmTimezone() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Bangkok"));
            Instant expected = Instant.parse("2026-12-11T02:00:00.123456Z");
            ErrorLogEntity log = errors.saveAndFlush(log(project(), "timezone", expected, expected));
            Instant raw = jdbc.queryForObject("SELECT OCCURRED_DATE FROM LL_ERROR_LOG WHERE ID = ?",
                    (rs, row) -> rs.getTimestamp(1, Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant(), log.getId());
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
        ProjectEntity project = project();
        ErrorLogEntity original = log(project, "version-conflict", null, null);
        long futureEpoch = Instant.now().plusSeconds(86400).toEpochMilli();
        original.setModifiedEpochMs(futureEpoch);
        errors.saveAndFlush(original);
        EntityManager first = entityManagerFactory.createEntityManager();
        EntityManager second = entityManagerFactory.createEntityManager();
        try {
            first.getTransaction().begin();
            second.getTransaction().begin();
            ErrorLogEntity a = first.find(ErrorLogEntity.class, original.getId());
            ErrorLogEntity b = second.find(ErrorLogEntity.class, original.getId());
            a.setNameFunction("Cập nhật thứ nhất");
            first.getTransaction().commit();
            b.setNameFunction("Cập nhật đã cũ");
            assertThatThrownBy(second::flush).isInstanceOf(OptimisticLockException.class);
            second.getTransaction().rollback();
            ErrorLogEntity stored = errors.findById(original.getId()).get();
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

    private ProjectEntity project() {
        ProjectEntity value = new ProjectEntity();
        value.setCodeProject("TEST_" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT));
        value.setNameProject("Dự án kiểm thử");
        return projects.saveAndFlush(value);
    }

    private DeveloperEntity developer() {
        String unique = UUID.randomUUID().toString();
        DeveloperEntity value = new DeveloperEntity();
        value.setCodeDeveloper("TEST_" + unique);
        value.setUsername("test_" + unique);
        value.setPasswordHash("test-only-encoded-password");
        value.setNameDeveloper("Dev kiểm thử");
        return developers.saveAndFlush(value);
    }

    private ErrorLogEntity log(ProjectEntity project, String code, Instant occurred, Instant received) {
        ErrorLogEntity value = new ErrorLogEntity();
        value.setIdProject(project.getId());
        value.setCodeEvent(code);
        value.setLogException("java.lang.NullPointerException: Lỗi minh họa");
        value.setKeyHash(String.join("", Collections.nCopies(64, "a")));
        value.setOccurredDate(occurred);
        value.setReceivedDate(received);
        return value;
    }

    private AnalysisJobEntity job(ErrorLogEntity log) {
        AnalysisJobEntity value = new AnalysisJobEntity();
        value.setIdLog(log.getId());
        return jobs.saveAndFlush(value);
    }

    private AiAnalysisEntity analysis(ErrorLogEntity log, String summary) {
        AiAnalysisEntity value = new AiAnalysisEntity();
        value.setIdLog(log.getId());
        value.setSummary(summary);
        value.setSuspectedCause("Đối tượng chưa được khởi tạo");
        value.setSuggestedFix("Kiểm tra dữ liệu đầu vào");
        value.setDurationMs(10L);
        return analyses.saveAndFlush(value);
    }

    private NotificationEntity notification(ErrorLogEntity log, DeveloperEntity developer) {
        NotificationEntity value = new NotificationEntity();
        value.setIdLog(log.getId());
        value.setIdDeveloper(developer.getId());
        value.setKeyDedupe("test:" + UUID.randomUUID());
        value.setTitle("Có lỗi mới");
        value.setContent("Bấm để xem chẩn đoán");
        return notifications.saveAndFlush(value);
    }
}
