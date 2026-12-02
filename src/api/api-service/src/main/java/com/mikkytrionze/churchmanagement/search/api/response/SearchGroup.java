package com.mikkytrionze.churchmanagement.search.api.response;

import java.util.List;

public record SearchGroup(
        String type,
        String label,
        long total,
        boolean hasMore,
        List<SearchResult> results) {
}
