package com.mikkytrionze.churchmanagement.search.api.response;

import java.util.List;

public record SearchResult(
        String type,
        long id,
        String title,
        String subtitle,
        String context,
        String targetPath,
        List<String> facets) {
}
