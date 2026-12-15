package com.loglens.client.model;

/**
 * Safe error code only: never retain provider response bodies, prompts, tokens or private keys.
 */
public final class ProcessingFailure extends RuntimeException {
    private final int retryAfterSeconds;
    private final boolean permanent;

    public ProcessingFailure(String code) {
        this(code, 0, false);
    }

    public ProcessingFailure(String code, int retryAfterSeconds, boolean permanent) {
        super(code);
        this.retryAfterSeconds = Math.min(3600, Math.max(0, retryAfterSeconds));
        this.permanent = permanent;
    }

    public int getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

    public boolean isPermanent() {
        return permanent;
    }
}
