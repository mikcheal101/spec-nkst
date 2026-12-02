package com.mikkytrionze.churchmanagement.search.domain.model;

import java.util.List;

/** Results for one record type. {@code total} is the scoped count before the page limit. */
public record SearchGroup(
        SearchEntityType type,
        String label,
        long total,
        boolean hasMore,
        List<SearchResult> results) {

    public SearchGroup {
        results = results == null ? List.of() : List.copyOf(results);
    }
}
