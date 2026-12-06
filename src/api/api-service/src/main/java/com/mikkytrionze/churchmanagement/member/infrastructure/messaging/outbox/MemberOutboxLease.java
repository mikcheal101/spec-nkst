package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberOutboxEvent.Status;
import com.mikkytrionze.churchmanagement.shared.outbox.OutboxLeaseSupport;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Short claim/finalize transactions; no broker I/O is performed while holding a lease. */
@Component
@RequiredArgsConstructor
public class MemberOutboxLease {

    private final MemberOutboxRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public MemberOutboxEvent claim(Long eventId, Instant now, Instant staleBefore, String worker) {
        return OutboxLeaseSupport.claim(eventId, now, staleBefore, worker,
                id -> repository.findById(id).orElse(null),
                (id, claimedAt, claimedBy, stale, maxAttempts, pending, inProgress) ->
                        repository.claimById(id, claimedAt, claimedBy, stale, maxAttempts, pending, inProgress),
                (event, claimedAt, claimedBy) -> {
                    event.setClaimedAt(claimedAt);
                    event.setClaimedBy(claimedBy);
                },
                MemberEventOutbox.MAX_ATTEMPTS, Status.PENDING, Status.IN_PROGRESS);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<MemberOutboxEvent> claimBatch(int batchSize, Instant now, Instant staleBefore,
                                              String worker) {
        return OutboxLeaseSupport.claimBatch(batchSize, staleBefore,
                (pending, inProgress, stale, maxAttempts, page) ->
                        repository.findClaimableIds(pending, inProgress, stale, maxAttempts, page),
                eventId -> claim(eventId, now, staleBefore, worker),
                Status.PENDING, Status.IN_PROGRESS, MemberEventOutbox.MAX_ATTEMPTS);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean finalize(Long eventId, String worker, MemberOutboxEvent.Status status,
                            int attempts, String error, Instant now) {
        Instant sentAt = status == MemberOutboxEvent.Status.SENT ? now : null;
        return OutboxLeaseSupport.finalize(eventId, worker, status, attempts, error, sentAt,
                (id, claimedBy, claimedStatus, claimedAttempts, claimedError, claimedSentAt, inProgress) ->
                        repository.finalizeClaim(id, claimedBy, claimedStatus, claimedAttempts,
                                claimedError, claimedSentAt, inProgress),
                MemberOutboxEvent.Status.IN_PROGRESS);
    }
}
