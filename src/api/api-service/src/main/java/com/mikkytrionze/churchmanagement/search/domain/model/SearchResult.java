package com.mikkytrionze.churchmanagement.search.domain.model;

import java.util.List;

/** A single hydrated result. Display data always comes from MySQL, never from the index alone. */
public record SearchResult(
        SearchEntityType type,
        long id,
        String title,
        String subtitle,
        String context,
        String targetPath,
        List<String> facets) {

    public SearchResult {
        facets = facets == null ? List.of() : List.copyOf(facets);
    }
}
