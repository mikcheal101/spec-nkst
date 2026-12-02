package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Transactional outbox for member-created events. Enqueue participates in the member
 * transaction; dispatch runs only after commit, claims rows with a short lease, and keeps
 * the immutable {@code event_id} for consumer deduplication.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberEventOutbox {

    public static final int MAX_ATTEMPTS = 5;
    public static final String EVENT_TYPE = "member-created";

    private final MemberOutboxRepository repository;
    private final MemberOutboxLease lease;
    private final MemberEventPublisher eventPublisher;
    private final MeterRegistry meterRegistry;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private String workerId = UUID.randomUUID().toString();
    private long staleLeaseMs = 60_000L;
    private int batchSize = 100;

    @Value("${members.outbox.lease-ms:60000}")
    void setStaleLeaseMs(long staleLeaseMs) {
        this.staleLeaseMs = Math.max(1L, staleLeaseMs);
    }

    @Value("${members.outbox.batch-size:100}")
    void setBatchSize(int batchSize) {
        this.batchSize = Math.max(1, batchSize);
    }

    /** Must be called inside the member transaction so a rollback leaves no row. */
    public Enqueued enqueueMemberCreated(Long memberId, String username, List<String> roles) {
        if (memberId == null) {
            throw new IllegalArgumentException("Member event requires a member id");
        }
        String eventId = UUID.randomUUID().toString();
        MemberCreatedEvent event = MemberCreatedEvent.builder()
                .eventId(eventId)
                .memberId(memberId)
                .username(username)
                .roles(roles)
                .build();
        String payload;
        try {
            payload = objectMapper.writeValueAsString(event);
        } catch (Exception serialization) {
            throw new IllegalStateException("Unable to serialize member-created event", serialization);
        }
        MemberOutboxEvent saved = repository.saveAndFlush(MemberOutboxEvent.builder()
                .eventId(eventId)
                .eventType(EVENT_TYPE)
                .memberId(memberId)
                .payload(payload)
                .status(MemberOutboxEvent.Status.PENDING)
                .attempts(0)
                .createdAt(Instant.now())
                .build());
        return new Enqueued(saved.getId(), eventId);
    }

    public void dispatch(Long outboxId) {
        if (outboxId == null) return;
        Instant now = Instant.now();
        MemberOutboxEvent claimed = lease.claim(outboxId, now, now.minusMillis(staleLeaseMs), workerId);
        if (claimed == null) return;
        dispatchClaimed(claimed);
    }

    public int dispatchPending() {
        Instant now = Instant.now();
        List<MemberOutboxEvent> claimed = lease.claimBatch(batchSize, now,
                now.minusMillis(staleLeaseMs), workerId);
        claimed.forEach(this::dispatchClaimed);
        return claimed.size();
    }

    private void dispatchClaimed(MemberOutboxEvent row) {
        int attempts = row.getAttempts() == null ? 0 : row.getAttempts();
        try {
            MemberCreatedEvent event = objectMapper.readValue(row.getPayload(), MemberCreatedEvent.class);
            eventPublisher.publishMemberCreated(event);
            lease.finalize(row.getId(), workerId, MemberOutboxEvent.Status.SENT, attempts, null, Instant.now());
        } catch (Exception failure) {
            int nextAttempts = attempts + 1;
            MemberOutboxEvent.Status next = nextAttempts >= MAX_ATTEMPTS
                    ? MemberOutboxEvent.Status.FAILED
                    : MemberOutboxEvent.Status.PENDING;
            String reason = failure.getMessage() == null
                    ? failure.getClass().getSimpleName()
                    : failure.getMessage();
            if (reason.length() > 512) reason = reason.substring(0, 512);
            lease.finalize(row.getId(), workerId, next, nextAttempts, reason, Instant.now());
            meterRegistry.counter("member.outbox.dispatch.failure").increment();
            if (next == MemberOutboxEvent.Status.FAILED) {
                log.error("Member outbox event {} reached terminal FAILED: {}", row.getId(), reason);
            } else {
                log.warn("Member outbox event {} remains PENDING after {} attempt(s): {}",
                        row.getId(), nextAttempts, reason);
            }
        }
    }

    public record Enqueued(Long id, String eventId) {
    }
}
