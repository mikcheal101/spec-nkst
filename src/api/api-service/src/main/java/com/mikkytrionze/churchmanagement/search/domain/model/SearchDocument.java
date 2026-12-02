package com.mikkytrionze.churchmanagement.search.domain.model;

import java.util.Map;

/** A derived index document. {@code documentVersion} is sent as the external_gte version. */
public record SearchDocument(
        SearchEntityType type,
        long id,
        Map<String, Object> fields,
        long documentVersion) {

    public SearchDocument {
        if (type == null) {
            throw new IllegalArgumentException("type is required");
        }
        fields = fields == null ? Map.of() : Map.copyOf(fields);
    }
}
