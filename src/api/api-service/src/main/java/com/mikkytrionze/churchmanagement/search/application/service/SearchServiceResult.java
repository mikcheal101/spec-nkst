package com.mikkytrionze.churchmanagement.search.application.service;

import com.mikkytrionze.churchmanagement.search.domain.model.SearchGroup;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchQuery;
import java.util.List;

/** Internal result of a search request, mapped to the API response by the controller. */
public record SearchServiceResult(
        SearchQuery query,
        String backend,
        boolean degraded,
        long tookMs,
        List<SearchGroup> groups) {

    public SearchServiceResult {
        groups = groups == null ? List.of() : List.copyOf(groups);
    }
}
