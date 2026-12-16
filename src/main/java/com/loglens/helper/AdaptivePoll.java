package com.loglens.helper;

import java.util.concurrent.TimeUnit;

/** Keeps empty queues and unavailable storage quiet without losing durable jobs. */
public final class AdaptivePoll {
    private long idleUntil, failureUntil, lastFailureLog;
    private int emptyChecks, failures;
    private boolean signaled;

    public synchronized boolean ready() {
        long now = System.nanoTime();
        if ((idleUntil != 0 && idleUntil - now > 0) ||
                (failureUntil != 0 && failureUntil - now > 0)) return false;
        signaled = false;
        return true;
    }

    public synchronized void wake() {
        signaled = true;
        idleUntil = 0;
        emptyChecks = 0;
        // New messages must not bypass a storage/provider failure cooldown.
    }

    public synchronized void idle(long minimumMs, long maximumMs) {
        failures = 0;
        failureUntil = 0;
        if (signaled) return;
        long delay = Math.min(maximumMs, minimumMs * (1L << Math.min(emptyChecks++, 16)));
        idleUntil = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delay);
    }

    public synchronized void busy() {
        emptyChecks = failures = 0;
        idleUntil = failureUntil = 0;
    }

    public synchronized long failed() {
        long seconds = Math.min(300, 5L << Math.min(failures++, 6));
        failureUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        return seconds;
    }

    public synchronized void retryAfter(long seconds) {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(Math.max(1, Math.min(3600, seconds)));
        if (failureUntil == 0 || until - failureUntil > 0) failureUntil = until;
    }

    public synchronized boolean logFailure() {
        long now = System.nanoTime();
        if (lastFailureLog != 0 && now - lastFailureLog < TimeUnit.MINUTES.toNanos(1)) return false;
        lastFailureLog = now;
        return true;
    }
}
