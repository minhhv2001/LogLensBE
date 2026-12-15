package com.loglens.service.notification.model.object;

import java.time.Instant;

public final class PushDelivery {
    public final Long id;

    public final Long logId;

    public final Long recipientId;
    public final int attempt;
    public final Instant lease;
    public final String token;

    public final String title;
    public final boolean eligible;

    public PushDelivery(Long id, Long logId, int attempt, Instant lease, String token, boolean eligible) {
        this(id, logId, attempt, lease, token, eligible, null);
    }

    public PushDelivery(Long id, Long logId, int attempt, Instant lease, String token, boolean eligible,
            Long recipientId) {
        this(id, logId, attempt, lease, token, eligible, recipientId, null);
    }

    public PushDelivery(Long id, Long logId, int attempt, Instant lease, String token, boolean eligible,
            Long recipientId, String title) {
        this.title = title;
        this.id = id;
        this.logId = logId;
        this.attempt = attempt;
        this.lease = lease;
        this.token = token;
        this.eligible = eligible;
        this.recipientId = recipientId;
    }
}
