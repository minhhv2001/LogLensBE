package com.loglens.helper;

/** Workers receive this event only after the transaction committing new work succeeds. */
public final class QueueWorkAvailable {
    public enum Queue { ANALYSIS, PUSH }
    private final Queue queue;

    public QueueWorkAvailable(Queue queue) {
        this.queue = queue;
    }

    public Queue getQueue() {
        return queue;
    }
}
