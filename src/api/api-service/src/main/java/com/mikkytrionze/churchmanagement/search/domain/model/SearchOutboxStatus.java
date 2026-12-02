package com.mikkytrionze.churchmanagement.search.domain.model;

/** Lifecycle of a durable search-index outbox row. */
public enum SearchOutboxStatus {
    PENDING,
    IN_PROGRESS,
    SENT,
    FAILED
}
