package com.loglens.config.authentication;

import com.loglens.config.exception.IngestException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Bounded process-local throttling; OTP attempts are also persisted in LL_DEVELOPER.
 */
@Component
public class AuthRateLimiter {
    private static final class Bucket {
        long end;
        int count;

        Bucket(long end) {
            this.end = end;
        }
    }

    private final Map<String, Bucket> values = new HashMap<>();

    public synchronized void check(String key, int maximum, long seconds) {
        long now = System.currentTimeMillis();
        Bucket value = values.get(key);
        if (value == null || value.end <= now) {
            if (values.size() >= 10000) values.entrySet().removeIf(entry -> entry.getValue().end <= now);
            if (values.size() >= 10000) throw limited();
            value = new Bucket(now + seconds * 1000);
            values.put(key, value);
        }
        if (++value.count > maximum) throw limited();
    }

    private IngestException limited() {
        return new IngestException(HttpStatus.TOO_MANY_REQUESTS, "AUTH_RATE_LIMIT",
                "Quá nhiều lần thử. Vui lòng chờ rồi thử lại.");
    }
}
