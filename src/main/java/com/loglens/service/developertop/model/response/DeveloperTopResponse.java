package com.loglens.service.developertop.model.response;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * Author ranking. Assigned developers are deliberately not used for attribution.
 */
@Getter
@AllArgsConstructor
public final class DeveloperTopResponse {
    private final String timeZone;

    private final String fromDate;

    private final String toDate;

    private final String metric;
    private final long from;

    private final long toExclusive;

    private final long generatedAt;

    private final long totalIncidents;

    private final long totalOccurrences;
    private final long attributedIncidents;

    private final long attributedOccurrences;

    private final long unknownIncidents;

    private final long unknownOccurrences;

    private final long legacyIncidents;
    private final int developerCount;

    private final int participatingDevelopers;
    private final boolean hasMore;
    private final List<Entry> developers;

    @Getter
    @AllArgsConstructor
    public static final class Entry {
        private final Long developerId;
        private final String code, name, avatarImage;
        private final int rank;
        private final long incidents, occurrences, metricValue;
        private final Long lastOccurredAt;
    }
}
