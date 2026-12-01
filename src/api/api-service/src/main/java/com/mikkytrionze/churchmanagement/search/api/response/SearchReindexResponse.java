package com.mikkytrionze.churchmanagement.search.api.response;

import java.time.Instant;
import java.util.List;

public record SearchReindexResponse(
        String jobId,
        boolean accepted,
        List<String> types,
        boolean dryRun,
        Instant startedAt) {
}
