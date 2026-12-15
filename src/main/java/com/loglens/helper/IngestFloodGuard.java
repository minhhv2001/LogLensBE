package com.loglens.helper;

import com.loglens.config.exception.IngestException;
import org.springframework.http.HttpStatus;

import java.util.HashMap;
import java.util.Map;

/**
 * Bounded process-local token bucket, before stack normalization/DB access. Excess is rejected, never falsely acknowledged.
 */
public final class IngestFloodGuard {
    private static final class Bucket {
        double tokens;
        long tick, seen;

        Bucket(double tokens, long tick) {
            this.tokens = tokens;
            this.tick = this.seen = tick;
        }
    }

    private final Map<String, Bucket> buckets = new HashMap<>();

    public synchronized void acquire(String project, int rate, int burst) {
        long now = System.nanoTime();
        Bucket bucket = buckets.get(project);
        if (bucket == null) {
            if (buckets.size() >= 1024)
                buckets.entrySet().removeIf(entry -> now - entry.getValue().seen > 60000000000L);
            if (buckets.size() >= 1024) throw limited();
            bucket = new Bucket(Math.max(1, burst), now);
            buckets.put(project, bucket);
        }
        bucket.tokens = Math.min(Math.max(1, burst),
                bucket.tokens + Math.max(0, now - bucket.tick) / 1000000000.0 * Math.max(1, rate));
        bucket.tick = bucket.seen = now;
        if (bucket.tokens < 1) throw limited();
        bucket.tokens -= 1;
    }

    private IngestException limited() {
        return new IngestException(HttpStatus.TOO_MANY_REQUESTS, "INGEST_RATE_LIMIT",
                "Nguồn đang gửi quá nhanh. Giảm tần suất/gom log tại nguồn và gửi lại cùng eventId sau khi chờ.");
    }
}
