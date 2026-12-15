package com.loglens.service;

import lombok.extern.log4j.Log4j2;


import com.loglens.config.ProcessingProperties;
import com.loglens.integration.AnalysisResult;
import com.loglens.integration.ProcessingFailure;
import com.loglens.oracle.entity.*;
import com.loglens.oracle.repository.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Short database transactions only. Provider HTTP calls happen after claim commits.
 */
@Service
@Log4j2
public class AnalysisQueueService {
    public static final class Claim {
        public final Long jobId;
        public final String token;
        public final LlErrorLog log;
        public final boolean resultExists;

        public Claim(Long jobId, String token, LlErrorLog log, boolean resultExists) {
            this.jobId = jobId;
            this.token = token;
            this.log = log;
            this.resultExists = resultExists;
        }
    }

    private final LlAnalysisJobRepository jobs;
    private final LlErrorLogRepository errors;
    private final LlAiAnalysisRepository analyses;
    private final LlNotificationRepository notifications;
    private final LlDeveloperRepository developers;
    private final LlProjectRepository projects;
    private final ProcessingProperties properties;
    private final TransactionTemplate tx;
    @org.springframework.beans.factory.annotation.Autowired
    private IncidentNotificationPublisher notificationPublisher;
    private final String workerId = "analysis-" + UUID.randomUUID();

    public AnalysisQueueService(LlAnalysisJobRepository jobs, LlErrorLogRepository errors, LlAiAnalysisRepository analyses,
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

    static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public Optional<Claim> claimNext() {
        return tx.execute(status -> {
            Instant now = now();
            for (LlAnalysisJob candidate : jobs.findClaimable(now, PageRequest.of(0, 10))) {
                if (candidate.getCountAttempt() >= candidate.getMaxAttempt()) {
                    Optional<LlAnalysisJob> locked = jobs.findByIdForUpdate(candidate.getId());
                    if (locked.isPresent() && due(locked.get(), now) && locked.get().getCountAttempt() >= locked.get().getMaxAttempt()) {
                        LlAnalysisJob exhausted = locked.get();
                        exhausted.setStatus(LlAnalysisJob.DEAD);
                        exhausted.setFinishedDate(now);
                        exhausted.setLastError("ANALYSIS_ATTEMPTS_EXHAUSTED");
                        clearLease(exhausted);
                        jobs.saveAndFlush(exhausted);
                        log.warn("ANALYSIS_EXHAUSTED jobId={} logId={} attempts={}", exhausted.getId(), exhausted.getIdLog(), exhausted.getCountAttempt());
                    }
                    continue;
                }
                String token = UUID.randomUUID().toString();
                Instant expires = now.plusSeconds(properties.getAnalysis().getLeaseSeconds());
                if (jobs.claim(candidate.getId(), workerId, token, now, expires) != 1) continue;
                LlAnalysisJob job = jobs.findById(candidate.getId()).orElseThrow(() -> new IllegalStateException("CLAIMED_JOB_MISSING"));
                Optional<LlErrorLog> log = errors.findById(job.getIdLog());
                if (!log.isPresent()) {
                    job.setStatus(LlAnalysisJob.DEAD);
                    job.setLastError("SOURCE_LOG_MISSING");
                    job.setFinishedDate(now);
                    clearLease(job);
                    jobs.saveAndFlush(job);
                    AnalysisQueueService.log.error("ANALYSIS_SOURCE_MISSING jobId={} logId={}", job.getId(), job.getIdLog());
                    continue;
                }
                return Optional.of(new Claim(job.getId(), token, log.get(), analyses.existsByIdLog(job.getIdLog())));
            }
            return Optional.empty();
        });
    }

    public boolean complete(Claim claim, AnalysisResult result) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            Instant now = now();
            Optional<LlAnalysisJob> locked = jobs.findByIdForUpdate(claim.jobId);
            if (!locked.isPresent() || !owned(locked.get(), claim, now)) return false;
            LlAnalysisJob job = locked.get();
            LlErrorLog log = errors.findByIdForUpdate(job.getIdLog()).orElseThrow(() -> new ProcessingFailure("SOURCE_LOG_MISSING", 0, true));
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
            log.setModifiedEpochMs(log.getModifiedEpochMs() == null ? now.toEpochMilli() : Math.max(now.toEpochMilli(), log.getModifiedEpochMs() + 1));
            errors.saveAndFlush(log);
            job.setStatus(LlAnalysisJob.SUCCEEDED);
            job.setFinishedDate(now);
            job.setLastError(null);
            clearLease(job);
            jobs.saveAndFlush(job);
            return true;
        }));
    }

    public boolean fail(Claim claim, ProcessingFailure failure) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            Instant now = now();
            Optional<LlAnalysisJob> locked = jobs.findByIdForUpdate(claim.jobId);
            if (!locked.isPresent() || !owned(locked.get(), claim, now)) return false;
            LlAnalysisJob job = locked.get();
            boolean dead = failure.isPermanent() || job.getCountAttempt() >= job.getMaxAttempt();
            job.setStatus(dead ? LlAnalysisJob.DEAD : LlAnalysisJob.RETRY_WAIT);
            job.setLastError(failure.getMessage());
            job.setFinishedDate(dead ? now : null);
            if (!dead) {
                long delay = Math.min(3600L, (long) properties.getAnalysis().getRetryDelaySeconds() * (1L << Math.min(10, Math.max(0, job.getCountAttempt() - 1))));
                job.setReadyDate(now.plusSeconds(Math.max(delay, failure.getRetryAfterSeconds())));
            }
            clearLease(job);
            jobs.saveAndFlush(job);
            if(dead){
                LlErrorLog log=errors.findByIdForUpdate(job.getIdLog()).orElseThrow(()->new ProcessingFailure("SOURCE_LOG_MISSING",0,true));
                String project=projects.findById(log.getIdProject()).map(LlProject::getCodeProject).orElse("#"+log.getIdProject());
                notificationPublisher.publish(log,project,null,now,LlAnalysisJob.DEAD);
            }
            return true;
        }));
    }

    private void createNotifications(LlErrorLog log, LlAiAnalysis analysis, Instant now) {
        String project = projects.findById(log.getIdProject()).map(LlProject::getCodeProject).orElse("#" + log.getIdProject());
        notificationPublisher.publish(log, project, analysis, now);
    }

    private static boolean owned(LlAnalysisJob job, Claim claim, Instant now) {
        return LlAnalysisJob.PROCESSING.equals(job.getStatus()) && claim.token.equals(job.getLockToken()) && job.getLockExpiredDate() != null && job.getLockExpiredDate().isAfter(now);
    }

    private static boolean due(LlAnalysisJob job, Instant now) {
        return ((LlAnalysisJob.PENDING.equals(job.getStatus()) || LlAnalysisJob.RETRY_WAIT.equals(job.getStatus())) && !job.getReadyDate().isAfter(now)) || (LlAnalysisJob.PROCESSING.equals(job.getStatus()) && (job.getLockExpiredDate() == null || !job.getLockExpiredDate().isAfter(now)));
    }

    private static void clearLease(LlAnalysisJob job) {
        job.setLockedBy(null);
        job.setLockToken(null);
        job.setLockedDate(null);
        job.setLockExpiredDate(null);
    }
}
