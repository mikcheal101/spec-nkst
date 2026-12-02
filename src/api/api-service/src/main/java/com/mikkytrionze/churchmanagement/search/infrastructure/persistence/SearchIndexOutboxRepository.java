package com.mikkytrionze.churchmanagement.search.infrastructure.persistence;

import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchIndexEventType;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchOutboxStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** T019 - claim/finalize operations for the search outbox. */
@Repository
public interface SearchIndexOutboxRepository extends JpaRepository<SearchIndexOutboxEvent, Long> {

    @Query(value = """
            SELECT * FROM search_index_outbox
            WHERE status = 'PENDING'
              AND (next_attempt_at IS NULL OR next_attempt_at <= :now)
            ORDER BY id
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<SearchIndexOutboxEvent> findNextEligible(@Param("now") Instant now, @Param("limit") int limit);

    @Modifying
    @Query(value = """
            UPDATE search_index_outbox
            SET status = 'IN_PROGRESS', claimed_at = :now, claimed_by = :workerId
            WHERE id = :id AND status = 'PENDING'
            """, nativeQuery = true)
    int claim(@Param("id") Long id, @Param("workerId") String workerId, @Param("now") Instant now);

    @Modifying
    @Query(value = """
            UPDATE search_index_outbox
            SET status = 'SENT', sent_at = :sentAt, claimed_at = NULL, claimed_by = NULL, last_error = NULL
            WHERE id = :id
            """, nativeQuery = true)
    int finalizeSent(@Param("id") Long id, @Param("sentAt") Instant sentAt);

    @Modifying
    @Query(value = """
            UPDATE search_index_outbox
            SET status = :status, attempts = :attempts, next_attempt_at = :nextAttemptAt,
                last_error = :lastError, claimed_at = NULL, claimed_by = NULL
            WHERE id = :id
            """, nativeQuery = true)
    int finalizeFailure(@Param("id") Long id,
                        @Param("status") String status,
                        @Param("attempts") int attempts,
                        @Param("nextAttemptAt") Instant nextAttemptAt,
                        @Param("lastError") String lastError);

    @Modifying
    @Query(value = """
            UPDATE search_index_outbox
            SET status = 'PENDING', claimed_at = NULL, claimed_by = NULL
            WHERE status = 'IN_PROGRESS' AND claimed_at < :threshold
            """, nativeQuery = true)
    int reclaimExpired(@Param("threshold") Instant threshold);

    @Modifying
    @Query(value = """
            INSERT INTO search_index_outbox
                (event_id, schema_version, event_type, entity_type, entity_id, document_version, status, attempts, trace_id, created_at)
            VALUES
                (:eventId, 1, :eventType, :entityType, :entityId, :documentVersion, 'PENDING', 0, :traceId, :createdAt)
            ON DUPLICATE KEY UPDATE
                document_version = document_version + 1,
                status = 'PENDING',
                attempts = 0,
                next_attempt_at = NULL,
                claimed_at = NULL,
                claimed_by = NULL,
                sent_at = NULL
            """, nativeQuery = true)
    int insertOrBumpDuplicate(@Param("eventId") String eventId,
                              @Param("eventType") String eventType,
                              @Param("entityType") String entityType,
                              @Param("entityId") Long entityId,
                              @Param("documentVersion") Long documentVersion,
                              @Param("traceId") String traceId,
                              @Param("createdAt") Instant createdAt);

    /** Re-queues terminal failures after an operator fixes the underlying cause. */
    @Modifying
    @Query(value = """
            UPDATE search_index_outbox
            SET status = 'PENDING', attempts = 0, next_attempt_at = NULL,
                claimed_at = NULL, claimed_by = NULL, last_error = NULL
            WHERE status = 'FAILED'
            """, nativeQuery = true)
    int requeueFailed();

    /**
     * Replays every row created after the reindex snapshot so mutations committed while the
     * rebuild was running are re-applied to the newly swapped index.
     */
    @Modifying
    @Query(value = """
            UPDATE search_index_outbox
            SET status = 'PENDING', attempts = 0, next_attempt_at = NULL,
                claimed_at = NULL, claimed_by = NULL, last_error = NULL, sent_at = NULL
            WHERE created_at >= :since AND status <> 'PENDING'
            """, nativeQuery = true)
    int requeueCreatedSince(@Param("since") Instant since);

    @Query("SELECT MAX(e.documentVersion) FROM SearchIndexOutboxEvent e WHERE e.entityType = :entityType AND e.entityId = :entityId")
    Optional<Long> findMaxDocumentVersion(@Param("entityType") SearchEntityType entityType,
                                          @Param("entityId") Long entityId);

    /** Serializes version allocation for one entity across concurrent mutation transactions. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT e FROM SearchIndexOutboxEvent e
            WHERE e.entityType = :entityType AND e.entityId = :entityId
            ORDER BY e.documentVersion DESC
            """)
    List<SearchIndexOutboxEvent> lockLatest(@Param("entityType") SearchEntityType entityType,
                                            @Param("entityId") Long entityId,
                                            Pageable pageable);

    long countByStatus(SearchOutboxStatus status);

    boolean existsByEntityTypeAndEntityIdAndDocumentVersionAndEventType(
            SearchEntityType entityType, Long entityId, Long documentVersion, SearchIndexEventType eventType);
}
