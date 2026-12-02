package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Short claim/finalize transactions; no broker I/O is performed while holding a lease. */
@Component
@RequiredArgsConstructor
public class MemberOutboxLease {

    private final MemberOutboxRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public MemberOutboxEvent claim(Long eventId, Instant now, Instant staleBefore, String worker) {
        MemberOutboxEvent before = repository.findById(eventId).orElse(null);
        if (before == null) return null;
        int claimed = repository.claimById(eventId, now, worker, staleBefore,
                MemberEventOutbox.MAX_ATTEMPTS, MemberOutboxEvent.Status.PENDING,
                MemberOutboxEvent.Status.IN_PROGRESS);
        if (claimed != 1) return null;
        before.setClaimedAt(now);
        before.setClaimedBy(worker);
        return before;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<MemberOutboxEvent> claimBatch(int batchSize, Instant now, Instant staleBefore,
                                              String worker) {
        List<Long> candidates = repository.findClaimableIds(MemberOutboxEvent.Status.PENDING,
                MemberOutboxEvent.Status.IN_PROGRESS, staleBefore, MemberEventOutbox.MAX_ATTEMPTS,
                PageRequest.of(0, Math.max(1, batchSize)));
        List<MemberOutboxEvent> claimed = new ArrayList<>();
        for (Long eventId : candidates) {
            MemberOutboxEvent row = claim(eventId, now, staleBefore, worker);
            if (row != null) claimed.add(row);
        }
        return claimed;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean finalize(Long eventId, String worker, MemberOutboxEvent.Status status,
                            int attempts, String error, Instant now) {
        Instant sentAt = status == MemberOutboxEvent.Status.SENT ? now : null;
        return repository.finalizeClaim(eventId, worker, status, attempts, error, sentAt,
                MemberOutboxEvent.Status.IN_PROGRESS) == 1;
    }
}
