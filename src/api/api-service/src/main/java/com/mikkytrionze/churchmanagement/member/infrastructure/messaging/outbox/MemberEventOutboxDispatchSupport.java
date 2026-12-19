package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;

/**
 * Claimed-row dispatch execution for {@link MemberEventOutbox}.
 *
 * <p>Extracted from {@code MemberEventOutbox} (T088 file-ceiling split):
 * pure method move with zero behavior change. Constants stay on the owner
 * and are referenced qualified.
 */
@Slf4j
final class MemberEventOutboxDispatchSupport {

    private MemberEventOutboxDispatchSupport() {
    }

    static void dispatchClaimed(MemberOutboxEvent row,
                                ObjectMapper objectMapper,
                                MemberEventPublisher eventPublisher,
                                MemberOutboxLease lease,
                                String workerId,
                                MeterRegistry meterRegistry) {
        int attempts = row.getAttempts() == null ? 0 : row.getAttempts();
        try {
            if (MemberEventOutbox.TIER_CHANGED_EVENT_TYPE.equals(row.getEventType())) {
                com.mikkytrionze.churchmanagement.member.tier.MemberTierChangedEvent event =
                        objectMapper.readValue(row.getPayload(),
                                com.mikkytrionze.churchmanagement.member.tier.MemberTierChangedEvent.class);
                eventPublisher.publishTierChanged(event);
            } else if (MemberEventOutbox.DELETED_EVENT_TYPE.equals(row.getEventType())) {
                MemberDeletedEvent event = objectMapper.readValue(row.getPayload(), MemberDeletedEvent.class);
                eventPublisher.publishMemberDeleted(event);
            } else {
                MemberCreatedEvent event = objectMapper.readValue(row.getPayload(), MemberCreatedEvent.class);
                eventPublisher.publishMemberCreated(event);
            }
            lease.finalize(row.getId(), workerId, MemberOutboxEvent.Status.SENT, attempts, null,
                    java.time.Instant.now());
        } catch (Exception failure) {
            handleFailure(row, lease, workerId, attempts, failure, meterRegistry);
        }
    }

    private static void handleFailure(MemberOutboxEvent row, MemberOutboxLease lease, String workerId,
                                      int attempts, Exception failure, MeterRegistry meterRegistry) {
        int nextAttempts = attempts + 1;
        MemberOutboxEvent.Status next = nextAttempts >= MemberEventOutbox.MAX_ATTEMPTS
                ? MemberOutboxEvent.Status.FAILED
                : MemberOutboxEvent.Status.PENDING;
        String reason = failure.getMessage() == null
                ? failure.getClass().getSimpleName()
                : failure.getMessage();
        if (reason.length() > MemberEventOutbox.MAX_LAST_ERROR_CHARS) {
            reason = reason.substring(0, MemberEventOutbox.MAX_LAST_ERROR_CHARS);
        }
        lease.finalize(row.getId(), workerId, next, nextAttempts, reason, java.time.Instant.now());
        meterRegistry.counter("member.outbox.dispatch.failure").increment();
        if (next == MemberOutboxEvent.Status.FAILED) {
            log.error("Member outbox event {} reached terminal FAILED: {}", row.getId(), reason);
        } else {
            log.warn("Member outbox event {} remains PENDING after {} attempt(s): {}",
                    row.getId(), nextAttempts, reason);
        }
    }
}
