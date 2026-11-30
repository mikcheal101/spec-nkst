package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent.Status;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.ChurchAdminOutboxRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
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
        ChurchAdminOutboxEvent before = repository.findById(eventId).orElse(null);
        if (before == null) return null;

        int claimed = repository.claimById(eventId, now, worker, staleBefore,
                ChurchAdminEventOutbox.MAX_ATTEMPTS, Status.PENDING, Status.IN_PROGRESS);
        if (claimed != 1) return null;

        before.setClaimedAt(now);
        before.setClaimedBy(worker);
        return before;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<ChurchAdminOutboxEvent> claimBatch(int batchSize, Instant now,
                                                   Instant staleBefore, String worker) {
        List<Long> candidates = repository.findClaimableIds(Status.PENDING, Status.IN_PROGRESS,
                staleBefore, ChurchAdminEventOutbox.MAX_ATTEMPTS,
                PageRequest.of(0, Math.max(1, batchSize)));
        List<ChurchAdminOutboxEvent> claimed = new ArrayList<>();
        for (Long eventId : candidates) {
            ChurchAdminOutboxEvent row = claim(eventId, now, staleBefore, worker);
            if (row != null) claimed.add(row);
        }
        return claimed;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean finalize(Long eventId, String worker, Status status, int attempts,
                            String error, Instant now) {
        Instant sentAt = status == Status.SENT ? now : null;
        return repository.finalizeClaim(eventId, worker, status, attempts, error, sentAt,
                Status.IN_PROGRESS) == 1;
    }
}
