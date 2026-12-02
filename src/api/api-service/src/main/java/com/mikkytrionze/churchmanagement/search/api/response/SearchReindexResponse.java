package com.mikkytrionze.churchmanagement.search.api.response;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Result of a synchronous administrative reindex. */
public record SearchReindexResponse(
        boolean completed,
        List<String> types,
        boolean dryRun,
        Instant startedAt,
        Instant completedAt,
        Map<String, Long> indexedCounts) {
}
