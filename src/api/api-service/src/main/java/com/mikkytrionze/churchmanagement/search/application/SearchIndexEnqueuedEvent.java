package com.mikkytrionze.churchmanagement.search.application;

/** Published after the outbox row is written so dispatch can start after commit. */
public record SearchIndexEnqueuedEvent(
        com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType entityType,
        Long entityId) {
}
