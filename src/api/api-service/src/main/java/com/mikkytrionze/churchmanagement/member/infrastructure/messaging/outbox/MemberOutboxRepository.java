package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Repository
public interface MemberOutboxRepository extends JpaRepository<MemberOutboxEvent, Long> {

    @Query("""
            select e.id from MemberOutboxEvent e
            where e.attempts < :maxAttempts
              and (e.status = :pending
                   or (e.status = :inProgress
                       and (e.claimedAt is null or e.claimedAt < :staleBefore)))
            order by e.createdAt asc, e.id asc
            """)
    List<Long> findClaimableIds(@Param("pending") MemberOutboxEvent.Status pending,
                                @Param("inProgress") MemberOutboxEvent.Status inProgress,
                                @Param("staleBefore") Instant staleBefore,
                                @Param("maxAttempts") int maxAttempts,
                                Pageable pageable);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("""
            update MemberOutboxEvent e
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
                  @Param("pending") MemberOutboxEvent.Status pending,
                  @Param("inProgress") MemberOutboxEvent.Status inProgress);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("""
            update MemberOutboxEvent e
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
                      @Param("status") MemberOutboxEvent.Status status,
                      @Param("attempts") int attempts,
                      @Param("error") String error,
                      @Param("sentAt") Instant sentAt,
                      @Param("inProgress") MemberOutboxEvent.Status inProgress);
}
