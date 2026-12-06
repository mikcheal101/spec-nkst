package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.gateway.ChurchAdminEventPublisher;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent.Status;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.ChurchAdminOutboxRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Transactional outbox for church-admin role events. Enqueue is part of the caller's
 * transaction; dispatch claims rows with a short lease, publishes only after the
 * caller commits, and finalizes SENT/PENDING/FAILED based on the broker acknowledgement.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChurchAdminEventOutbox {

    public static final int MAX_ATTEMPTS = 5;

    /** Single definitions of the lease-claim defaults, referenced by the field initializers and the {@code @Value} defaults. */
    public static final long DEFAULT_STALE_LEASE_MS = 60_000L;
    public static final int DEFAULT_BATCH_SIZE = 100;

    static final String METRIC_STALE_RECLAIMED = "church.admin.outbox.claim.stale.reclaimed";
    static final String METRIC_CLAIM_CONFLICT = "church.admin.outbox.claim.conflict";
    static final String METRIC_DISPATCH_FAILURE = "church.admin.outbox.dispatch.failure";
    static final String METRIC_TERMINAL_FAILURE = "church.admin.outbox.dispatch.terminal";

    private final ChurchAdminOutboxRepository outboxRepository;
    private final ChurchAdminEventPublisher eventPublisher;
    private final ChurchAdminOutboxLease lease;
    private final MeterRegistry meterRegistry;

    private String workerId = UUID.randomUUID().toString();
    private long staleLeaseMs = DEFAULT_STALE_LEASE_MS;
    private int batchSize = DEFAULT_BATCH_SIZE;

    @Value("${church-admin.outbox.lease-ms:" + DEFAULT_STALE_LEASE_MS + "}")
    void setStaleLeaseMs(long staleLeaseMs) {
        this.staleLeaseMs = Math.max(1L, staleLeaseMs);
    }

    @Value("${church-admin.outbox.batch-size:" + DEFAULT_BATCH_SIZE + "}")
    void setBatchSize(int batchSize) {
        this.batchSize = Math.max(1, batchSize);
    }

    public Long enqueueChurchAdminUpdated(boolean activate, Long churchId, Long memberId) {
        if (memberId == null) {
            throw new IllegalArgumentException("Role event requires a member id");
        }
        ChurchAdminOutboxEvent event = ChurchAdminOutboxEvent.builder()
                .eventType("CHURCH_ADMIN_UPDATED")
                .churchId(churchId)
                .memberId(memberId)
                .activate(activate)
                .status(Status.PENDING)
                .attempts(0)
                .createdAt(Instant.now())
                .build();
        ChurchAdminOutboxEvent saved = outboxRepository.saveAndFlush(event);
        if (saved == null || saved.getId() == null) {
            throw new IllegalStateException("Role event outbox did not persist an id");
        }
        return saved.getId();
    }

    public void dispatch(Long eventId) {
        if (eventId == null) return;
        Instant now = Instant.now();
        ChurchAdminOutboxEvent claimed = lease.claim(eventId, now, staleBefore(now), workerId);
        if (claimed == null) {
            meterRegistry.counter(METRIC_CLAIM_CONFLICT).increment();
            return;
        }
        recordStaleIfApplicable(claimed);
        dispatchClaimed(claimed);
    }

    public int dispatchPending() {
        Instant now = Instant.now();
        List<ChurchAdminOutboxEvent> claimedRows =
                lease.claimBatch(batchSize, now, staleBefore(now), workerId);
        claimedRows.forEach(this::recordStaleIfApplicable);
        claimedRows.forEach(this::dispatchClaimed);
        return claimedRows.size();
    }

    private Instant staleBefore(Instant now) {
        return now.minusMillis(staleLeaseMs);
    }

    private void recordStaleIfApplicable(ChurchAdminOutboxEvent claimed) {
        if (claimed.getStatus() == Status.IN_PROGRESS) {
            meterRegistry.counter(METRIC_STALE_RECLAIMED).increment();
        }
    }

    private void dispatchClaimed(ChurchAdminOutboxEvent event) {
        int attempts = event.getAttempts() == null ? 0 : event.getAttempts();
        try {
            eventPublisher.publishChurchAdminUpdated(ChurchAdminUpdatedEvent.builder()
                    .eventId(String.valueOf(event.getId()))
                    .activate(Boolean.TRUE.equals(event.getActivate()))
                    .churchId(event.getChurchId())
                    .memberId(event.getMemberId())
                    .build());
            if (!lease.finalize(event.getId(), workerId, Status.SENT, attempts, null, Instant.now())) {
                log.warn("Church admin outbox event {} lost its lease before SENT could be recorded", event.getId());
                meterRegistry.counter(METRIC_CLAIM_CONFLICT).increment();
            }
        } catch (RuntimeException ex) {
            handleFailure(event, attempts, ex);
        }
    }

    private void handleFailure(ChurchAdminOutboxEvent event, int attempts, RuntimeException ex) {
        int nextAttempts = attempts + 1;
        Status nextStatus = nextAttempts >= MAX_ATTEMPTS ? Status.FAILED : Status.PENDING;
        String error = trimError(ex);
        boolean finalized = lease.finalize(event.getId(), workerId, nextStatus, nextAttempts,
                error, Instant.now());
        meterRegistry.counter(METRIC_DISPATCH_FAILURE).increment();

        if (nextStatus == Status.FAILED) {
            log.error("Church admin outbox event {} reached terminal FAILED state after {} attempts: {}",
                    event.getId(), nextAttempts, error);
            meterRegistry.counter(METRIC_TERMINAL_FAILURE).increment();
        } else {
            log.warn("Church admin outbox event {} remains PENDING after {} attempt(s): {}",
                    event.getId(), nextAttempts, error);
        }

        if (!finalized) {
            log.warn("Church admin outbox event {} lost its lease while recording failure", event.getId());
            meterRegistry.counter(METRIC_CLAIM_CONFLICT).increment();
        }
    }

    private String trimError(RuntimeException ex) {
        String message = ex.getMessage() == null || ex.getMessage().isBlank()
                ? ex.getClass().getSimpleName()
                : ex.getMessage();
        return message.length() > 512 ? message.substring(0, 512) : message;
    }
}
