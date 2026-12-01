package com.mikkytrionze.churchmanagement.search.api.response;

import java.util.List;

public record SearchResponse(
        String query,
        String normalizedQuery,
        String backend,
        boolean degraded,
        long tookMs,
        List<SearchGroup> groups) {
}
