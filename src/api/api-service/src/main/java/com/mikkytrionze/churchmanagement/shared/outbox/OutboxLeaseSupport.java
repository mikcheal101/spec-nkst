package com.mikkytrionze.churchmanagement.shared.outbox;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.PageRequest;

/**
 * Single definition of the outbox lease-claim shape (HYG-DEAD-006). The member and
 * church-admin leases keep their own bean types, entity types, and status enums, but
 * delegate every claim/finalize transaction here so the SQL-transaction semantics stay
 * identical by construction. Transaction boundaries are unchanged: callers keep their
 * {@code REQUIRES_NEW} annotations and this helper runs inside them.
 */
public final class OutboxLeaseSupport {

    private OutboxLeaseSupport() {}

    @FunctionalInterface
    public interface ClaimById<S> {
        int claim(Long eventId, Instant now, String worker, Instant staleBefore,
                  int maxAttempts, S pending, S inProgress);
    }

    @FunctionalInterface
    public interface FindClaimableIds<S> {
        List<Long> find(S pending, S inProgress, Instant staleBefore, int maxAttempts, PageRequest page);
    }

    @FunctionalInterface
    public interface FinalizeClaim<S> {
        int finalize(Long eventId, String worker, S status, int attempts,
                     String error, Instant sentAt, S inProgress);
    }

    @FunctionalInterface
    public interface MarkClaimed<E> {
        void mark(E event, Instant now, String worker);
    }

    public static <E, S> E claim(Long eventId, Instant now, Instant staleBefore, String worker,
                                 Function<Long, E> finder, ClaimById<S> claimer,
                                 MarkClaimed<E> marker,
                                 int maxAttempts, S pending, S inProgress) {
        E before = finder.apply(eventId);
        if (before == null) {
            return null;
        }
        int claimed = claimer.claim(eventId, now, worker, staleBefore, maxAttempts, pending, inProgress);
        if (claimed != 1) {
            return null;
        }
        marker.mark(before, now, worker);
        return before;
    }

    public static <E, S> List<E> claimBatch(int batchSize, Instant staleBefore,
                                            FindClaimableIds<S> finder, Function<Long, E> claimOne,
                                            S pending, S inProgress, int maxAttempts) {
        List<Long> candidates = finder.find(pending, inProgress, staleBefore, maxAttempts,
                PageRequest.of(0, Math.max(1, batchSize)));
        List<E> claimed = new ArrayList<>();
        for (Long eventId : candidates) {
            E row = claimOne.apply(eventId);
            if (row != null) {
                claimed.add(row);
            }
        }
        return claimed;
    }

    public static <E, S> boolean finalize(Long eventId, String worker, S status, int attempts,
                                          String error, Instant sentAt,
                                          FinalizeClaim<S> finalizer, S inProgress) {
        return finalizer.finalize(eventId, worker, status, attempts, error, sentAt, inProgress) == 1;
    }
}
