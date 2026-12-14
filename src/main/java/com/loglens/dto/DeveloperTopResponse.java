package com.loglens.dto;

import java.util.List;
import lombok.*;

/** Author ranking. Assigned developers are deliberately not used for attribution. */
@Getter @AllArgsConstructor
public final class DeveloperTopResponse {
    private final String timeZone, fromDate, toDate, metric;
    private final long from, toExclusive, generatedAt, totalIncidents, totalOccurrences;
    private final long attributedIncidents, attributedOccurrences, unknownIncidents, unknownOccurrences, legacyIncidents;
    private final int developerCount, participatingDevelopers;
    private final boolean hasMore;
    private final List<Entry> developers;
    @Getter @AllArgsConstructor
    public static final class Entry {
        private final Long developerId;
        private final String code, name, avatarImage;
        private final int rank;
        private final long incidents, occurrences, metricValue;
        private final Long lastOccurredAt;
    }
}
