package com.mikkytrionze.churchmanagement.search.domain.model;

import java.util.Set;

/**
 * A validated search request. The normalized query is the NFKC, whitespace-collapsed, lower-cased
 * form used for matching; the original form is kept for the response and logging safe fields only.
 */
public record SearchQuery(
        String trimmedQuery,
        String originalQuery,
        String normalizedQuery,
        Set<SearchEntityType> types,
        int limit,
        int page,
        boolean includeEmpty) {

    public SearchQuery {
        trimmedQuery = trimmedQuery == null ? "" : trimmedQuery;
        originalQuery = originalQuery == null ? trimmedQuery : originalQuery;
        normalizedQuery = normalizedQuery == null ? trimmedQuery : normalizedQuery;
        types = types == null ? Set.of() : Set.copyOf(types);
        if (limit < 1 || limit > 50) {
            throw new IllegalArgumentException("limit must be between 1 and 50");
        }
        if (page < 0) {
            throw new IllegalArgumentException("page must be 0 or greater");
        }
    }
}
