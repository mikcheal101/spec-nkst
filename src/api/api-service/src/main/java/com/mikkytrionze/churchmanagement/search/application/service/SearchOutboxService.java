package com.mikkytrionze.churchmanagement.search.application.service;

import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchIndexEventType;
import com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxRepository;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * T020 - writes the durable index intent in the caller's transaction. An enqueue failure propagates
 * so the business mutation rolls back instead of losing the index update.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchOutboxService {

    private static final int MAX_TRACE_ID_LENGTH = 64;

    private final SearchIndexOutboxRepository repository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Transactional(propagation = Propagation.REQUIRED)
    public void enqueueUpsert(SearchEntityType entityType, Long entityId, long version, String traceId) {
        enqueue(SearchIndexEventType.UPSERT, entityType, entityId, version, traceId);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void enqueueDelete(SearchEntityType entityType, Long entityId, long version, String traceId) {
        enqueue(SearchIndexEventType.DELETE, entityType, entityId, version, traceId);
    }

    private void enqueue(SearchIndexEventType eventType,
                         SearchEntityType entityType,
                         Long entityId,
                         long version,
                         String traceId) {
        if (entityType == null || entityId == null) {
            throw new IllegalArgumentException("entityType and entityId are required for a search index event");
        }
        if (version < 0) {
            throw new IllegalArgumentException("documentVersion must not be negative");
        }
        java.util.List<com.mikkytrionze.churchmanagement.search.infrastructure.persistence.SearchIndexOutboxEvent> latest =
                repository.lockLatest(entityType, entityId, PageRequest.of(0, 1));
        long previousVersion = latest == null || latest.isEmpty()
                ? repository.findMaxDocumentVersion(entityType, entityId).orElse(-1L)
                : latest.getFirst().getDocumentVersion();
        long documentVersion = previousVersion >= 0 && version <= previousVersion
                ? previousVersion + 1
                : version;
        repository.insertOrBumpDuplicate(
                UUID.randomUUID().toString(),
                eventType.name(),
                entityType.name(),
                entityId,
                documentVersion,
                truncate(traceId),
                Instant.now());
        log.debug("Enqueued search index {} for {}:{} at version {}",
                eventType, entityType, entityId, documentVersion);
        eventPublisher.publishEvent(new com.mikkytrionze.churchmanagement.search.application.SearchIndexEnqueuedEvent(
                entityType, entityId));
    }

    /** Re-queues terminal failures so an operator can retry after fixing the cause. */
    @Transactional(propagation = Propagation.REQUIRED)
    public int requeueFailed() {
        int requeued = repository.requeueFailed();
        if (requeued > 0) {
            log.info("Re-queued {} terminal search-index outbox rows", requeued);
        }
        return requeued;
    }

    private String truncate(String traceId) {
        if (traceId == null) {
            return null;
        }
        return traceId.length() <= MAX_TRACE_ID_LENGTH
                ? traceId
                : traceId.substring(0, MAX_TRACE_ID_LENGTH);
    }
}
