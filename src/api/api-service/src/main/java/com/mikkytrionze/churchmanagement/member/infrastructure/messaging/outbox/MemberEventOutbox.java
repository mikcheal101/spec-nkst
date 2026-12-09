package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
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
@Service
@RequiredArgsConstructor
public class MemberEventOutbox {

    public static final int MAX_ATTEMPTS = 5;
    public static final String EVENT_TYPE = "member-created";
    public static final String DELETED_EVENT_TYPE = "member-deleted";
    public static final String TIER_CHANGED_EVENT_TYPE = "member-tier-changed";

    /** Single definition of the outbox error-truncation bound, shared with the column mapping. */
    public static final int MAX_LAST_ERROR_CHARS = 512;

    /** Single definitions of the lease-claim defaults, referenced by the field initializers and the {@code @Value} defaults. */
    public static final long DEFAULT_STALE_LEASE_MS = 60_000L;
    public static final int DEFAULT_BATCH_SIZE = 100;

    private final MemberOutboxRepository repository;
    private final MemberOutboxLease lease;
    private final MemberEventPublisher eventPublisher;
    private final MeterRegistry meterRegistry;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private String workerId = UUID.randomUUID().toString();
    private long staleLeaseMs = DEFAULT_STALE_LEASE_MS;
    private int batchSize = DEFAULT_BATCH_SIZE;

    @Value("${members.outbox.lease-ms:" + DEFAULT_STALE_LEASE_MS + "}")
    void setStaleLeaseMs(long staleLeaseMs) {
        this.staleLeaseMs = Math.max(1L, staleLeaseMs);
    }

    @Value("${members.outbox.batch-size:" + DEFAULT_BATCH_SIZE + "}")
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

    /** Must be called inside the member transaction so a rollback leaves no row. */
    public Enqueued enqueueMemberDeleted(Long memberId, Long userId, String username) {
        if (memberId == null) {
            throw new IllegalArgumentException("Member event requires a member id");
        }
        String eventId = UUID.randomUUID().toString();
        MemberDeletedEvent event = MemberDeletedEvent.builder()
                .eventId(eventId)
                .memberId(memberId)
                .userId(userId)
                .username(username)
                .build();
        String payload;
        try {
            payload = objectMapper.writeValueAsString(event);
        } catch (Exception serialization) {
            throw new IllegalStateException("Unable to serialize member-deleted event", serialization);
        }
        MemberOutboxEvent saved = repository.saveAndFlush(MemberOutboxEvent.builder()
                .eventId(eventId)
                .eventType(DELETED_EVENT_TYPE)
                .memberId(memberId)
                .payload(payload)
                .status(MemberOutboxEvent.Status.PENDING)
                .attempts(0)
                .createdAt(Instant.now())
                .build());
        return new Enqueued(saved.getId(), eventId);
    }

    /** Must be called inside the tier transaction so a rollback leaves no row. */
    public Enqueued enqueueTierChanged(Long memberId,
                                        com.mikkytrionze.churchmanagement.member.tier.MemberTierChangedEvent event) {
        if (memberId == null) {
            throw new IllegalArgumentException("Member event requires a member id");
        }
        String eventId = event.getEventId() == null ? UUID.randomUUID().toString() : event.getEventId();
        String payload;
        try {
            payload = objectMapper.writeValueAsString(event);
        } catch (Exception serialization) {
            throw new IllegalStateException("Unable to serialize member tier-changed event", serialization);
        }
        MemberOutboxEvent saved = repository.saveAndFlush(MemberOutboxEvent.builder()
                .eventId(eventId)
                .eventType(TIER_CHANGED_EVENT_TYPE)
                .memberId(memberId)
                .payload(payload)
                .status(MemberOutboxEvent.Status.PENDING)
                .attempts(0)
                .createdAt(Instant.now())
                .build());
        return new Enqueued(saved.getId(), eventId);
    }

    /**
     * Marks a row terminal without publishing. Used when provisioning proves the member has no
     * account to link, so the retry relay must not deliver a member-created event later.
     */    public void cancel(Long outboxId, String reason) {
        if (outboxId == null) return;
        repository.findById(outboxId).ifPresent(row -> {
            row.setStatus(MemberOutboxEvent.Status.FAILED);
            row.setLastError(reason == null ? "cancelled" : reason.substring(0, Math.min(reason.length(), MAX_LAST_ERROR_CHARS)));
            repository.save(row);
        });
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
        MemberEventOutboxDispatchSupport.dispatchClaimed(row, objectMapper, eventPublisher,
                lease, workerId, meterRegistry);
    }

    public record Enqueued(Long id, String eventId) {
    }
}
