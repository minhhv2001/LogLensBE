package com.loglens.util;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Timestamp precision shared by Oracle job leases and alert claims.
 */
public final class ProcessingTime {
    private ProcessingTime() {
    }

    public static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
