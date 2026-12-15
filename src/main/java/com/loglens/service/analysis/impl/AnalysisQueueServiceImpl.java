package com.loglens.service.analysis.impl;

import com.loglens.client.model.AnalysisResult;
import com.loglens.client.model.ProcessingFailure;
import com.loglens.config.application.ProcessingProperties;
import com.loglens.oracle.entity.LlAiAnalysis;
import com.loglens.oracle.entity.LlAnalysisJob;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.entity.LlProject;
import com.loglens.oracle.repository.LlAiAnalysisRepository;
import com.loglens.oracle.repository.LlAnalysisJobRepository;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.loglens.oracle.repository.LlErrorLogRepository;
import com.loglens.oracle.repository.LlNotificationRepository;
import com.loglens.oracle.repository.LlProjectRepository;
import com.loglens.service.analysis.AnalysisQueueService;
import com.loglens.service.analysis.model.object.AnalysisClaim;
import com.loglens.service.notification.IncidentNotificationPublisher;
import com.loglens.util.ProcessingTime;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.TransactionDefinition;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Short database transactions only. Provider HTTP calls happen after claim commits.
 */
@Service("analysisQueueService")
@Log4j2
public class AnalysisQueueServiceImpl implements AnalysisQueueService {

    private final LlAnalysisJobRepository jobs;
    private final LlErrorLogRepository errors;
    private final LlAiAnalysisRepository analyses;
    private final LlNotificationRepository notifications;
    private final LlDeveloperRepository developers;
    private final LlProjectRepository projects;
    private final ProcessingProperties properties;
    private final TransactionTemplate tx;
    @Autowired
    private IncidentNotificationPublisher notificationPublisher;
    private final String workerId = "analysis-" + UUID.randomUUID();

    public AnalysisQueueServiceImpl(LlAnalysisJobRepository jobs, LlErrorLogRepository errors,
            LlAiAnalysisRepository analyses,
            LlNotificationRepository notifications, LlDeveloperRepository developers, LlProjectRepository projects,
            ProcessingProperties properties, PlatformTransactionManager manager) {
        this.jobs = jobs;
        this.errors = errors;
        this.analyses = analyses;
        this.notifications = notifications;
        this.developers = developers;
        this.projects = projects;
        this.properties = properties;
        tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public Optional<AnalysisClaim> claimNext() {
        return tx.execute(status -> {
            Instant now = ProcessingTime.now();
            for (LlAnalysisJob candidate : jobs.findClaimable(now, PageRequest.of(0, 10))) {
                if (candidate.getCountAttempt() >= candidate.getMaxAttempt()) {
                    Optional<LlAnalysisJob> locked = jobs.findByIdForUpdate(candidate.getId());
                    if (locked.isPresent() && due(locked.get(), now) &&
                            locked.get().getCountAttempt() >= locked.get().getMaxAttempt()) {
                        LlAnalysisJob exhausted = locked.get();
                        exhausted.setStatus(LlAnalysisJob.DEAD);
                        exhausted.setFinishedDate(now);
                        exhausted.setLastError("ANALYSIS_ATTEMPTS_EXHAUSTED");
                        clearLease(exhausted);
                        jobs.saveAndFlush(exhausted);
                        log.warn("ANALYSIS_EXHAUSTED jobId={} logId={} attempts={}", exhausted.getId(),
                                exhausted.getIdLog(), exhausted.getCountAttempt());
                    }
                    continue;
                }
                String token = UUID.randomUUID().toString();
                Instant expires = now.plusSeconds(properties.getAnalysis().getLeaseSeconds());
                if (jobs.claim(candidate.getId(), workerId, token, now, expires) != 1) continue;
                LlAnalysisJob job = jobs.findById(candidate.getId())
                        .orElseThrow(() -> new IllegalStateException("CLAIMED_JOB_MISSING"));
                Optional<LlErrorLog> log = errors.findById(job.getIdLog());
                if (!log.isPresent()) {
                    job.setStatus(LlAnalysisJob.DEAD);
                    job.setLastError("SOURCE_LOG_MISSING");
                    job.setFinishedDate(now);
                    clearLease(job);
                    jobs.saveAndFlush(job);
                    AnalysisQueueService.log.error("ANALYSIS_SOURCE_MISSING jobId={} logId={}", job.getId(),
                            job.getIdLog());
                    continue;
                }
                return Optional.of(
                        new AnalysisClaim(job.getId(), token, log.get(), analyses.existsByIdLog(job.getIdLog())));
            }
            return Optional.empty();
        });
    }

    @Override
    public boolean complete(AnalysisClaim claim, AnalysisResult result) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            Instant now = ProcessingTime.now();
            Optional<LlAnalysisJob> locked = jobs.findByIdForUpdate(claim.jobId);
            if (!locked.isPresent() || !owned(locked.get(), claim, now)) return false;
            LlAnalysisJob job = locked.get();
            LlErrorLog log = errors.findByIdForUpdate(job.getIdLog())
                    .orElseThrow(() -> new ProcessingFailure("SOURCE_LOG_MISSING", 0, true));
            Optional<LlAiAnalysis> existing = analyses.findByIdLog(log.getId());
            LlAiAnalysis analysis;
            if (existing.isPresent()) analysis = existing.get();
            else {
                if (result == null) throw new ProcessingFailure("ANALYSIS_RESULT_MISSING");
                analysis = new LlAiAnalysis();
                analysis.setIdLog(log.getId());
                analysis.setSummary(result.getSummary());
                analysis.setSuspectedCause(result.getSuspectedCause());
                analysis.setSuggestedFix(result.getSuggestedFix());
                analysis.setEvidence(result.getEvidence());
                analysis.setSeverity(result.getSeverity());
                analysis.setSeverityReason(result.getSeverityReason());
                analysis.setEngine("AI");
                analysis.setProvider(result.getProvider());
                analysis.setNameModel(result.getModel());
                analysis.setDurationMs(result.getDurationMs());
                analysis.setAnalyzedDate(now);
                analysis = analyses.saveAndFlush(analysis);
            }
            createNotifications(log, analysis, now);
            // AI completion refreshes synchronization time; it never marks the developer's work as resolved.
            log.setModifiedEpochMs(log.getModifiedEpochMs() == null ? now.toEpochMilli() : Math.max(now.toEpochMilli(),
                    log.getModifiedEpochMs() + 1));
            errors.saveAndFlush(log);
            job.setStatus(LlAnalysisJob.SUCCEEDED);
            job.setFinishedDate(now);
            job.setLastError(null);
            clearLease(job);
            jobs.saveAndFlush(job);
            return true;
        }));
    }

    @Override
    public boolean fail(AnalysisClaim claim, ProcessingFailure failure) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            Instant now = ProcessingTime.now();
            Optional<LlAnalysisJob> locked = jobs.findByIdForUpdate(claim.jobId);
            if (!locked.isPresent() || !owned(locked.get(), claim, now)) return false;
            LlAnalysisJob job = locked.get();
            boolean dead = failure.isPermanent() || job.getCountAttempt() >= job.getMaxAttempt();
            job.setStatus(dead ? LlAnalysisJob.DEAD : LlAnalysisJob.RETRY_WAIT);
            job.setLastError(failure.getMessage());
            job.setFinishedDate(dead ? now : null);
            if (!dead) {
                long delay = Math.min(3600L, (long) properties.getAnalysis().getRetryDelaySeconds() *
                        (1L << Math.min(10, Math.max(0, job.getCountAttempt() - 1))));
                job.setReadyDate(now.plusSeconds(Math.max(delay, failure.getRetryAfterSeconds())));
            }
            clearLease(job);
            jobs.saveAndFlush(job);
            if (dead) {
                LlErrorLog log = errors.findByIdForUpdate(job.getIdLog())
                        .orElseThrow(() -> new ProcessingFailure("SOURCE_LOG_MISSING", 0, true));
                String project = projects.findById(log.getIdProject()).map(LlProject::getCodeProject)
                        .orElse("#" + log.getIdProject());
                notificationPublisher.publish(log, project, null, now, LlAnalysisJob.DEAD);
            }
            return true;
        }));
    }

    private void createNotifications(LlErrorLog log, LlAiAnalysis analysis, Instant now) {
        String project = projects.findById(log.getIdProject()).map(LlProject::getCodeProject)
                .orElse("#" + log.getIdProject());
        notificationPublisher.publish(log, project, analysis, now);
    }

    private static boolean owned(LlAnalysisJob job, AnalysisClaim claim, Instant now) {
        return LlAnalysisJob.PROCESSING.equals(job.getStatus()) && claim.token.equals(job.getLockToken()) &&
                job.getLockExpiredDate() != null && job.getLockExpiredDate().isAfter(now);
    }

    private static boolean due(LlAnalysisJob job, Instant now) {
        return ((LlAnalysisJob.PENDING.equals(job.getStatus()) || LlAnalysisJob.RETRY_WAIT.equals(job.getStatus())) &&
                !job.getReadyDate().isAfter(now)) || (LlAnalysisJob.PROCESSING.equals(job.getStatus()) &&
                (job.getLockExpiredDate() == null || !job.getLockExpiredDate().isAfter(now)));
    }

    private static void clearLease(LlAnalysisJob job) {
        job.setLockedBy(null);
        job.setLockToken(null);
        job.setLockedDate(null);
        job.setLockExpiredDate(null);
    }
}
