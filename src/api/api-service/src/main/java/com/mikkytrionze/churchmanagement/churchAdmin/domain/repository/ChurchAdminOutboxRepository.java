package com.mikkytrionze.churchmanagement.churchAdmin.domain.repository;

import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent.Status;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface ChurchAdminOutboxRepository extends JpaRepository<ChurchAdminOutboxEvent, Long> {

    /** Candidate ids for a bounded claim batch: PENDING or expired IN_PROGRESS rows. */
    @Query("""
            select e.id from ChurchAdminOutboxEvent e
            where e.attempts < :maxAttempts
              and (e.status = :pending
                   or (e.status = :inProgress
                       and (e.claimedAt is null or e.claimedAt < :staleBefore)))
            order by e.createdAt asc, e.id asc
            """)
    List<Long> findClaimableIds(@Param("pending") Status pending,
                                @Param("inProgress") Status inProgress,
                                @Param("staleBefore") Instant staleBefore,
                                @Param("maxAttempts") int maxAttempts,
                                Pageable pageable);

    /**
     * Atomic claim: exactly one dispatcher can flip a row to IN_PROGRESS. Runs in its
     * own short transaction so no database lock is held while Kafka is contacted.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("""
            update ChurchAdminOutboxEvent e
            set e.status = :inProgress, e.claimedAt = :now, e.claimedBy = :worker
            where e.id = :id
              and e.attempts < :maxAttempts
              and (e.status = :pending
                   or (e.status = :inProgress
                       and (e.claimedAt is null or e.claimedAt < :staleBefore)))
            """)
    int claimById(@Param("id") Long id,
                  @Param("now") Instant now,
                  @Param("worker") String worker,
                  @Param("staleBefore") Instant staleBefore,
                  @Param("maxAttempts") int maxAttempts,
                  @Param("pending") Status pending,
                  @Param("inProgress") Status inProgress);

    /**
     * Finalize only while this dispatcher still owns the lease. Explicit attempts keep
     * the retry count authoritative even if a stale owner was reclaimed in the meantime.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("""
            update ChurchAdminOutboxEvent e
            set e.status = :status,
                e.attempts = :attempts,
                e.lastError = :error,
                e.sentAt = :sentAt,
                e.claimedAt = null,
                e.claimedBy = null
            where e.id = :id and e.status = :inProgress and e.claimedBy = :worker
            """)
    int finalizeClaim(@Param("id") Long id,
                      @Param("worker") String worker,
                      @Param("status") Status status,
                      @Param("attempts") int attempts,
                      @Param("error") String error,
                      @Param("sentAt") Instant sentAt,
                      @Param("inProgress") Status inProgress);
}
