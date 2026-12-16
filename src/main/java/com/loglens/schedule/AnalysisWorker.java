package com.loglens.schedule;

import com.loglens.client.ai.LogAnalysisClient;
import com.loglens.client.model.AnalysisResult;
import com.loglens.client.model.ProcessingFailure;
import com.loglens.helper.AdaptivePoll;
import com.loglens.helper.QueueWorkAvailable;
import org.springframework.transaction.event.TransactionalEventListener;
import com.loglens.service.analysis.AnalysisQueueService;
import com.loglens.service.analysis.model.object.AnalysisClaim;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;
import java.util.Optional;

@Component
@Log4j2
public class AnalysisWorker {
    private final LogAnalysisClient client;
    private final AnalysisQueueService queue;
    private final AtomicBoolean running = new AtomicBoolean();
    private final AdaptivePoll poll = new AdaptivePoll();

    private volatile long cooldownUntil;
    @Value("${loglens.analysis.max-requests-per-minute:3}")
    private int maxPerMinute = 3;
    @Value("${loglens.analysis.max-requests-per-day:100}")
    private int maxPerDay = 100;
    private long minuteIndex = Long.MIN_VALUE;

    private long dayIndex = Long.MIN_VALUE;
    private int minuteCalls;

    private int dayCalls;

    public AnalysisWorker(LogAnalysisClient client, AnalysisQueueService queue) {
        this.client = client;
        this.queue = queue;
    }

    @TransactionalEventListener
    public void wake(QueueWorkAvailable event) {
        if (event.getQueue() == QueueWorkAvailable.Queue.ANALYSIS) poll.wake();
    }

    private boolean budgetAvailable() {
        long day = Math.floorDiv(System.currentTimeMillis(), 86400000L), minute = Math.floorDiv(System.nanoTime(),
                60000000000L);
        if (day != dayIndex) {
            dayIndex = day;
            dayCalls = 0;
        }
        if (minute != minuteIndex) {
            minuteIndex = minute;
            minuteCalls = 0;
        }
        boolean daily = dayCalls >= Math.max(1, maxPerDay), perMinute = minuteCalls >= Math.max(1, maxPerMinute);
        if (!daily && !perMinute) return true;
        long seconds = daily ? Math.max(1, (day + 1) * 86400 - System.currentTimeMillis() / 1000) : 60;
        cooldownUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        log.warn("ANALYSIS_BUDGET_REACHED period={} cooldownSeconds={} queuedJobsRemainPending=true",
                daily ? "daily" : "per-minute", seconds);
        return false;
    }

    @Scheduled(fixedDelayString = "${loglens.analysis.poll-delay-ms:1000}")
    public void processNext() {
        if (!poll.ready() || (cooldownUntil != 0 && cooldownUntil - System.nanoTime() > 0) || !client.isReady() ||
                !running.compareAndSet(false, true))
            return;
        AnalysisClaim claim = null;
        long started = System.nanoTime();
        try {
            if (!budgetAvailable()) return;
            Optional<AnalysisClaim> next = queue.claimNext();
            log.info("QUEUE_SCAN AI result={}", next.isPresent() ? "WORK" : "EMPTY");
            if (!next.isPresent()) {
                poll.idle(15000, 60000);
                return;
            }
            poll.busy();
            claim = next.get();
            log.info("ANALYSIS_START jobId={} cachedResult={}", claim.jobId, claim.resultExists);
            if (!claim.resultExists) {
                minuteCalls++;
                dayCalls++;
            }
            AnalysisResult result = claim.resultExists ? null : client.analyze(claim.log);
            boolean completed = queue.complete(claim, result);
            if (completed)
                log.info("ANALYSIS_COMMITTED jobId={} durationMs={}", claim.jobId,
                        (System.nanoTime() - started) / 1000000);
            else log.warn("ANALYSIS_LEASE_EXPIRED jobId={} resultDiscarded=true", claim.jobId);
        } catch (RuntimeException failure) {
            ProcessingFailure provider = failure instanceof ProcessingFailure ? (ProcessingFailure) failure : new ProcessingFailure(
                    "ANALYSIS_INTERNAL_ERROR");
            String code = provider.getMessage();
            if ("AI_HTTP_429".equals(code) || "AI_HTTP_401".equals(code) || "AI_HTTP_403".equals(code)) {
                int seconds = Math.max("AI_HTTP_429".equals(code) ? 60 : 300, provider.getRetryAfterSeconds());
                cooldownUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
                log.warn("ANALYSIS_PROVIDER_COOLDOWN code={} seconds={}", code, seconds);
            }
            if (claim != null) {
                log.warn("ANALYSIS_FAILED jobId={} code={} permanent={} retryAfterSeconds={} durationMs={}",
                        claim.jobId, code, provider.isPermanent(), provider.getRetryAfterSeconds(),
                        (System.nanoTime() - started) / 1000000, failure);
                try {
                    if (!queue.fail(claim, provider)) log.warn("ANALYSIS_FAILURE_LEASE_EXPIRED jobId={}", claim.jobId);
                } catch (RuntimeException storage) {
                    long delay = poll.failed();
                    if (poll.logFailure()) log.error("ANALYSIS_FAILURE_SAVE_UNAVAILABLE jobId={} retrySeconds={}",
                            claim.jobId, delay, storage);
                }
            } else {
                long delay = poll.failed();
                if (poll.logFailure()) log.error("ANALYSIS_QUEUE_UNAVAILABLE retrySeconds={}", delay, failure);
            }
        } finally {
            running.set(false);
        }
    }
}
