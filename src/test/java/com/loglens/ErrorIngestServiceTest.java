package com.loglens;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.ErrorIngestDao;
import com.loglens.oracle.entity.LlAnalysisJob;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.entity.LlProject;
import com.loglens.oracle.repository.LlAnalysisJobRepository;
import com.loglens.oracle.repository.LlErrorLogRepository;
import com.loglens.oracle.repository.LlProjectRepository;
import com.loglens.service.ingest.ErrorIngestService;
import com.loglens.service.ingest.ErrorPayloadNormalizer;
import com.loglens.service.ingest.impl.ErrorIngestServiceImpl;
import com.loglens.service.ingest.model.request.ErrorIngestRequest;
import com.loglens.service.ingest.model.response.ErrorIngestResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;

import javax.persistence.EntityManager;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Repository and transaction-manager doubles only; no SQL is executed.
 */
class ErrorIngestServiceTest {
    private final LlProjectRepository projects = mock(LlProjectRepository.class);
    private final LlErrorLogRepository errors = mock(LlErrorLogRepository.class);
    private final LlAnalysisJobRepository jobs = mock(LlAnalysisJobRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ErrorPayloadNormalizer normalizer = new ErrorPayloadNormalizer(new ObjectMapper());
    private final ErrorIngestService service = new ErrorIngestServiceImpl(projects, errors, jobs, normalizer,
            transactions, new ErrorIngestDao(mock(EntityManager.class)));
    private LlProject project;

    @BeforeEach
    void setup() {
        project = new LlProject();
        project.setId(10L);
        project.setCodeProject("HRM");
        project.setStatus(1);
        when(projects.findByCodeProject("HRM")).thenReturn(Optional.of(project));
        when(errors.findByIdProjectAndCodeEvent(anyLong(), anyString())).thenReturn(Optional.empty());
        when(transactions.getTransaction(any(TransactionDefinition.class))).thenAnswer(
                i -> new SimpleTransactionStatus());
        when(errors.saveAndFlush(any())).thenAnswer(i -> {
            LlErrorLog log = i.getArgument(0);
            log.setId(25L);
            return log;
        });
        when(jobs.saveAndFlush(any())).thenAnswer(i -> {
            LlAnalysisJob job = i.getArgument(0);
            job.setId(50L);
            return job;
        });
    }

    @Test
    void insertsLogAndPendingJobThenCommitsBeforeReturning202Data() {
        Instant before = Instant.now();
        ErrorIngestResponse response = service.accept(ErrorPayloadNormalizerTest.request());
        ArgumentCaptor<LlErrorLog> log = ArgumentCaptor.forClass(LlErrorLog.class);
        verify(errors).saveAndFlush(log.capture());
        ArgumentCaptor<LlAnalysisJob> job = ArgumentCaptor.forClass(LlAnalysisJob.class);
        verify(jobs).saveAndFlush(job.capture());
        assertThat(log.getValue().getIdProject()).isEqualTo(10);
        assertThat(log.getValue().getReceivedDate()).isBetween(before.minusMillis(1), Instant.now());
        assertThat(job.getValue().getIdLog()).isEqualTo(25);
        assertThat(job.getValue().getStatus()).isEqualTo("PENDING");
        assertThat(job.getValue().getReadyDate()).isEqualTo(log.getValue().getReceivedDate());
        assertThat(job.getValue().getCountAttempt()).isZero();
        assertThat(response.isDuplicate()).isFalse();
        assertThat(response.getLogId()).isEqualTo(25);
        verify(transactions).commit(any());
        verify(transactions, never()).rollback(any());
    }

    private LlErrorLog stored() {
        LlErrorLog log = normalizer.normalize(ErrorPayloadNormalizerTest.request()).log;
        log.setId(25L);
        log.setIdProject(10L);
        log.setReceivedDate(Instant.parse("2026-12-14T03:31:00Z"));
        LlAnalysisJob job = new LlAnalysisJob();
        job.setId(50L);
        job.setIdLog(25L);
        when(jobs.findByIdLog(25L)).thenReturn(Optional.of(job));
        return log;
    }

    @Test
    void exactRetryReturnsExistingStateWithoutResettingResolvedLogOrAddingJob() {
        LlErrorLog stored = stored();
        stored.setStatus(3);
        stored.setIdAssignedDeveloper(7L);
        when(errors.findByIdProjectAndCodeEvent(10L, "hrm-source-1")).thenReturn(Optional.of(stored));
        ErrorIngestResponse response = service.accept(ErrorPayloadNormalizerTest.request());
        assertThat(response.isDuplicate()).isTrue();
        assertThat(response.getStatus()).isEqualTo(3);
        assertThat(response.getReceivedAt()).isEqualTo(stored.getReceivedDate());
        verify(errors, never()).saveAndFlush(any());
        verify(jobs, never()).saveAndFlush(any());
    }

    @Test
    void changedPayloadForSameEventIdIs409AndNeverOverwrites() {
        LlErrorLog existing = stored();
        when(errors.findByIdProjectAndCodeEvent(10L, "hrm-source-1")).thenReturn(Optional.of(existing));
        ErrorIngestRequest request = ErrorPayloadNormalizerTest.request();
        request.setEnvironment("TEST");
        assertThatThrownBy(() -> service.accept(request)).isInstanceOfSatisfying(IngestException.class,
                e -> assertThat(e.getCode()).isEqualTo("EVENT_CONTENT_CONFLICT"));
        verify(errors, never()).saveAndFlush(any());
        verify(jobs, never()).saveAndFlush(any());
        verify(transactions).rollback(any());
    }

    @Test
    void failingJobRollsBackEntireTransactionAndDoesNotAcknowledgeSuccess() {
        doThrow(new DataIntegrityViolationException("test failure")).when(jobs).saveAndFlush(any());
        assertThatThrownBy(() -> service.accept(ErrorPayloadNormalizerTest.request())).isInstanceOf(
                DataIntegrityViolationException.class);
        verify(transactions, times(2)).rollback(any());
        verify(transactions, never()).commit(any());
    }

    @Test
    void concurrentDuplicateRecoversOnlyAfterRollbackInANewTransaction() {
        LlErrorLog winner = stored();
        when(errors.findByIdProjectAndCodeEvent(10L, "hrm-source-1")).thenReturn(Optional.empty(), Optional.of(winner));
        doThrow(new DataIntegrityViolationException("unique winner")).when(errors).saveAndFlush(any());
        ErrorIngestResponse response = service.accept(ErrorPayloadNormalizerTest.request());
        assertThat(response.isDuplicate()).isTrue();
        assertThat(response.getLogId()).isEqualTo(25);
        InOrder order = inOrder(transactions);
        order.verify(transactions).getTransaction(any());
        order.verify(transactions).rollback(any());
        order.verify(transactions).getTransaction(any());
        order.verify(transactions).commit(any());
        verify(jobs, never()).saveAndFlush(any());
    }

    @Test
    void concurrentDifferentPayloadRemains409() {
        LlErrorLog winner = stored();
        winner.setKeyHash("different");
        when(errors.findByIdProjectAndCodeEvent(10L, "hrm-source-1")).thenReturn(Optional.empty(), Optional.of(winner));
        doThrow(new DataIntegrityViolationException("unique winner")).when(errors).saveAndFlush(any());
        assertThatThrownBy(() -> service.accept(ErrorPayloadNormalizerTest.request())).isInstanceOfSatisfying(
                IngestException.class, e -> assertThat(e.getCode()).isEqualTo("EVENT_CONTENT_CONFLICT"));
    }

    @Test
    void failedCommitNeverReturnsAnAcceptedResponse() {
        doThrow(new TransactionSystemException("test commit failure")).when(
                transactions).commit(any());
        assertThatThrownBy(() -> service.accept(ErrorPayloadNormalizerTest.request())).isInstanceOf(
                TransactionSystemException.class);
        verify(transactions).commit(any());
    }

    @Test
    void unknownOrInactiveProjectNeverCreatesData() {
        when(projects.findByCodeProject("HRM")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.accept(ErrorPayloadNormalizerTest.request())).isInstanceOfSatisfying(
                IngestException.class, e -> assertThat(e.getCode()).isEqualTo("PROJECT_NOT_FOUND"));
        when(projects.findByCodeProject("HRM")).thenReturn(Optional.of(project));
        project.setStatus(0);
        assertThatThrownBy(() -> service.accept(ErrorPayloadNormalizerTest.request())).isInstanceOfSatisfying(
                IngestException.class, e -> assertThat(e.getCode()).isEqualTo("PROJECT_INACTIVE"));
        verify(errors, never()).saveAndFlush(any());
        verify(jobs, never()).saveAndFlush(any());
    }
}
