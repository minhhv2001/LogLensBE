package com.loglens;

import com.loglens.client.model.AnalysisResult;
import com.loglens.client.model.ProcessingFailure;
import com.loglens.config.application.ProcessingProperties;
import com.loglens.oracle.entity.LlAiAnalysis;
import com.loglens.oracle.entity.LlAnalysisJob;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.entity.LlNotification;
import com.loglens.oracle.entity.LlProject;
import com.loglens.oracle.repository.LlAiAnalysisRepository;
import com.loglens.oracle.repository.LlAnalysisJobRepository;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.loglens.oracle.repository.LlErrorLogRepository;
import com.loglens.oracle.repository.LlNotificationRepository;
import com.loglens.oracle.repository.LlProjectRepository;
import com.loglens.service.analysis.AnalysisQueueService;
import com.loglens.service.analysis.impl.AnalysisQueueServiceImpl;
import com.loglens.service.analysis.model.object.AnalysisClaim;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Transaction/repository doubles only. No database is created or queried.
 */
class AnalysisQueueServiceTest {
    private final LlAnalysisJobRepository jobs = mock(LlAnalysisJobRepository.class);
    private final LlErrorLogRepository errors = mock(LlErrorLogRepository.class);
    private final LlAiAnalysisRepository analyses = mock(LlAiAnalysisRepository.class);
    private final LlNotificationRepository notifications = mock(LlNotificationRepository.class);
    private final LlDeveloperRepository developers = mock(LlDeveloperRepository.class);
    private final LlProjectRepository projects = mock(LlProjectRepository.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final ProcessingProperties properties = new ProcessingProperties();
    private final AnalysisQueueService queue = new AnalysisQueueServiceImpl(jobs, errors, analyses, notifications,
            developers, projects, properties, manager);
    private LlAnalysisJob job;
    private LlErrorLog log;

    private AnalysisResult result() {
        return new AnalysisResult("Thiếu dữ liệu nhân viên", "employee có thể null", "Kiểm tra dữ liệu trước khi lưu",
                "Stack trace trỏ EmployeeService.java:128", "HIGH", "Chức năng lưu thất bại", "GEMINI", "test-model",
                12);
    }

    @BeforeEach
    void setup() {
        when(manager.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus());
        job = new LlAnalysisJob();
        job.setId(2L);
        job.setIdLog(3L);
        job.setReadyDate(Instant.now().minusSeconds(10));
        log = new LlErrorLog();
        log.setId(3L);
        log.setIdProject(10L);
        log.setLogException("java.lang.NullPointerException");
        when(jobs.findClaimable(any(), any())).thenReturn(new PageImpl<>(Collections.singletonList(job)));
        when(jobs.findById(2L)).thenReturn(Optional.of(job));
        when(jobs.findByIdForUpdate(2L)).thenReturn(Optional.of(job));
        when(errors.findById(3L)).thenReturn(Optional.of(log));
        when(analyses.findByIdLog(3L)).thenReturn(Optional.empty());
        when(jobs.claim(eq(2L), anyString(), anyString(), any(), any())).thenAnswer(i -> {
            job.setStatus("PROCESSING");
            job.setCountAttempt(job.getCountAttempt() + 1);
            job.setLockToken(i.getArgument(2));
            job.setLockExpiredDate(i.getArgument(4));
            return 1;
        });
        when(analyses.saveAndFlush(any())).thenAnswer(i -> {
            LlAiAnalysis a = i.getArgument(0);
            a.setId(8L);
            return a;
        });
        LlProject project = new LlProject();
        project.setCodeProject("HRM");
        when(projects.findById(10L)).thenReturn(Optional.of(project));
        LlDeveloper first = new LlDeveloper();
        first.setId(20L);
        LlDeveloper second = new LlDeveloper();
        second.setId(21L);
        when(developers.findByStatusOrderByIdAsc(eq(1), any())).thenReturn(
                new PageImpl<>(Arrays.asList(first, second)));
    }

    @Test
    void claimsOneJobWithFreshTokenAndCommitsBeforeProviderWork() {
        AnalysisClaim claim = queue.claimNext().get();
        assertThat(claim.jobId).isEqualTo(2);
        assertThat(claim.token).isEqualTo(job.getLockToken());
        assertThat(job.getCountAttempt()).isEqualTo(1);
        assertThat(job.getLockExpiredDate()).isAfter(Instant.now().plusSeconds(150));
        verify(manager).commit(any());
    }

    @Test
    void competingClaimCannotRunTheSameJob() {
        doReturn(0).when(jobs).claim(eq(2L), anyString(), anyString(), any(), any());
        assertThat(queue.claimNext()).isEmpty();
        verify(errors, never()).findById(any());
    }

    @Test
    void commitsAnalysisAndSeparateUnreadNotificationsForEveryActiveDeveloper() {
        AnalysisClaim claim = queue.claimNext().get();
        log.setStatus(3);
        log.setIdAssignedDeveloper(99L);
        assertThat(queue.complete(claim, result())).isTrue();
        ArgumentCaptor<LlAiAnalysis> analysis = ArgumentCaptor.forClass(LlAiAnalysis.class);
        verify(analyses).saveAndFlush(analysis.capture());
        assertThat(analysis.getValue().getEngine()).isEqualTo("AI");
        assertThat(analysis.getValue().getSeverity()).isEqualTo("HIGH");
        ArgumentCaptor<LlNotification> notices = ArgumentCaptor.forClass(LlNotification.class);
        verify(notifications, times(2)).save(notices.capture());
        assertThat(notices.getAllValues()).extracting(LlNotification::getIdDeveloper).containsExactly(20L, 21L);
        assertThat(notices.getAllValues()).allSatisfy(n -> {
            assertThat(n.getIdLog()).isEqualTo(3);
            assertThat(n.getReadDate()).isNull();
            assertThat(n.getStatusPush()).isEqualTo("PENDING");
            assertThat(n.getKeyDedupe()).isEqualTo("analysis:3");
        });
        assertThat(log.getStatus()).isEqualTo(3);
        assertThat(log.getIdAssignedDeveloper()).isEqualTo(99);
        assertThat(job.getStatus()).isEqualTo("SUCCEEDED");
        assertThat(job.getLockToken()).isNull();
    }

    @Test
    void staleWorkerCannotSaveAnalysisOrOverwriteFailureState() {
        AnalysisClaim claim = queue.claimNext().get();
        job.setLockToken("another-worker");
        assertThat(queue.complete(claim, result())).isFalse();
        assertThat(queue.fail(claim, new ProcessingFailure("AI_HTTP_429"))).isFalse();
        verify(analyses, never()).saveAndFlush(any());
        verify(notifications, never()).save(any());
    }

    @Test
    void expiredLeaseDiscardsProviderResult() {
        AnalysisClaim claim = queue.claimNext().get();
        job.setLockExpiredDate(Instant.now().minusSeconds(1));
        assertThat(queue.complete(claim, result())).isFalse();
        verify(analyses, never()).saveAndFlush(any());
    }

    @Test
    void quotaFailureBacksOffAndNeverCreatesFakeAnalysis() {
        AnalysisClaim claim = queue.claimNext().get();
        Instant before = Instant.now();
        assertThat(queue.fail(claim, new ProcessingFailure("AI_HTTP_429", 120, false))).isTrue();
        assertThat(job.getStatus()).isEqualTo("RETRY_WAIT");
        assertThat(job.getReadyDate()).isAfterOrEqualTo(before.plusSeconds(119));
        assertThat(job.getLastError()).isEqualTo("AI_HTTP_429");
        assertThat(job.getLockToken()).isNull();
        verifyNoInteractions(notifications);
        verify(analyses, never()).saveAndFlush(any());
    }

    @Test
    void lastAttemptAndExpiredLastLeaseBecomeDeadInsteadOfStickingForever() {
        AnalysisClaim claim = queue.claimNext().get();
        job.setCountAttempt(5);
        queue.fail(claim, new ProcessingFailure("AI_HTTP_503"));
        assertThat(job.getStatus()).isEqualTo("DEAD");
        job.setStatus("PROCESSING");
        job.setLockExpiredDate(Instant.now().minusSeconds(1));
        assertThat(queue.claimNext()).isEmpty();
        assertThat(job.getStatus()).isEqualTo("DEAD");
        assertThat(job.getLastError()).isEqualTo("ANALYSIS_ATTEMPTS_EXHAUSTED");
    }

    @Test
    void fanoutFailureRollsBackCompletionAndNeverAcknowledgesSucceeded() {
        AnalysisClaim claim = queue.claimNext().get();
        doThrow(new DataAccessResourceFailureException("fixture failure")).when(notifications)
                .save(any());
        assertThatThrownBy(() -> queue.complete(claim, result())).isInstanceOf(
                DataAccessResourceFailureException.class);
        assertThat(job.getStatus()).isEqualTo("PROCESSING");
        verify(manager).rollback(any());
    }

    @Test
    void existingAnalysisIsReusedAndDuplicateInboxRowsAreNotAdded() {
        LlAiAnalysis existing = new LlAiAnalysis();
        existing.setSummary("Đã phân tích");
        when(analyses.findByIdLog(3L)).thenReturn(Optional.of(existing));
        when(analyses.existsByIdLog(3L)).thenReturn(true);
        when(notifications.existsByIdDeveloperAndKeyDedupe(anyLong(), anyString())).thenReturn(true);
        AnalysisClaim claim = queue.claimNext().get();
        assertThat(claim.resultExists).isTrue();
        assertThat(queue.complete(claim, null)).isTrue();
        verify(analyses, never()).saveAndFlush(any());
        verify(notifications, never()).save(any());
    }
}
