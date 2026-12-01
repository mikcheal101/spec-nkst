package com.mikkytrionze.churchmanagement.search.domain.model;

/** Outbox operation applied to a derived search document. */
public enum SearchIndexEventType {
    UPSERT,
    DELETE
}
