package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent.Status;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.ChurchAdminOutboxRepository;
import com.mikkytrionze.churchmanagement.shared.outbox.OutboxLeaseSupport;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Short database transactions that claim and finalize outbox rows. The caller must
 * never hold a claim while waiting on Kafka; all network I/O happens between claim
 * and finalize.
 */
@Component
@RequiredArgsConstructor
public class ChurchAdminOutboxLease {

    private final ChurchAdminOutboxRepository repository;

    /**
     * Returns the pre-claim snapshot with the new owner attached, or null when another
     * dispatcher won the row. Keeping the original status lets the caller distinguish
     * a fresh PENDING claim from a stale IN_PROGRESS reclaim for metrics.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ChurchAdminOutboxEvent claim(Long eventId, Instant now, Instant staleBefore, String worker) {
        return OutboxLeaseSupport.claim(eventId, now, staleBefore, worker,
                id -> repository.findById(id).orElse(null),
                (id, claimedAt, claimedBy, stale, maxAttempts, pending, inProgress) ->
                        repository.claimById(id, claimedAt, claimedBy, stale, maxAttempts, pending, inProgress),
                (event, claimedAt, claimedBy) -> {
                    event.setClaimedAt(claimedAt);
                    event.setClaimedBy(claimedBy);
                },
                ChurchAdminEventOutbox.MAX_ATTEMPTS, Status.PENDING, Status.IN_PROGRESS);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<ChurchAdminOutboxEvent> claimBatch(int batchSize, Instant now,
                                                   Instant staleBefore, String worker) {
        return OutboxLeaseSupport.claimBatch(batchSize, staleBefore,
                (pending, inProgress, stale, maxAttempts, page) ->
                        repository.findClaimableIds(pending, inProgress, stale, maxAttempts, page),
                eventId -> claim(eventId, now, staleBefore, worker),
                Status.PENDING, Status.IN_PROGRESS, ChurchAdminEventOutbox.MAX_ATTEMPTS);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean finalize(Long eventId, String worker, Status status, int attempts,
                            String error, Instant now) {
        Instant sentAt = status == Status.SENT ? now : null;
        return OutboxLeaseSupport.finalize(eventId, worker, status, attempts, error, sentAt,
                (id, claimedBy, claimedStatus, claimedAttempts, claimedError, claimedSentAt, inProgress) ->
                        repository.finalizeClaim(id, claimedBy, claimedStatus, claimedAttempts,
                                claimedError, claimedSentAt, inProgress),
                Status.IN_PROGRESS);
    }
}
