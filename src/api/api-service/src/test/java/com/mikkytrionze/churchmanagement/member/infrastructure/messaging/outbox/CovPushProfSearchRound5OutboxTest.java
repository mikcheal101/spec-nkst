package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * T081 round-5: pins the reachable {@code MemberEventOutboxDispatchSupport}
 * failure branches (JaCoCo lines 50/51 null-message reason, 53/54 truncation)
 * and both {@code MemberOutboxDispatcher} outcomes (lines 19/20).
 */
class CovPushProfSearchRound5OutboxTest {

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    private String createdPayload() throws Exception {
        return objectMapper.writeValueAsString(MemberCreatedEvent.builder()
                .eventId("e-1").memberId(10L).username("ada").roles(java.util.List.of("R")).build());
    }

    private MemberOutboxEvent row(String payload, Integer attempts) {
        return MemberOutboxEvent.builder().id(1L).eventId("e-1")
                .eventType(MemberEventOutbox.EVENT_TYPE).memberId(10L).payload(payload)
                .status(MemberOutboxEvent.Status.PENDING).attempts(attempts)
                .createdAt(Instant.now()).build();
    }

    @Test
    void nullMessageFailureUsesSimpleName() throws Exception {
        MemberEventPublisher publisher = mock(MemberEventPublisher.class);
        MemberOutboxLease lease = mock(MemberOutboxLease.class);
        doThrow(new IllegalStateException()).when(publisher).publishMemberCreated(any());

        MemberEventOutboxDispatchSupport.dispatchClaimed(
                row(createdPayload(), 0), objectMapper, publisher, lease, "w1", meterRegistry);

        verify(lease).finalize(eq(1L), eq("w1"), eq(MemberOutboxEvent.Status.PENDING),
                eq(1), eq("IllegalStateException"), any(Instant.class));
        assertEquals(1.0, meterRegistry.counter("member.outbox.dispatch.failure").count());
    }

    @Test
    void longMessageFailureIsTruncatedToColumnBound() throws Exception {
        MemberEventPublisher publisher = mock(MemberEventPublisher.class);
        MemberOutboxLease lease = mock(MemberOutboxLease.class);
        doThrow(new IllegalStateException("x".repeat(600)))
                .when(publisher).publishMemberCreated(any());

        MemberEventOutboxDispatchSupport.dispatchClaimed(
                row(createdPayload(), 0), objectMapper, publisher, lease, "w1", meterRegistry);

        ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
        verify(lease).finalize(eq(1L), eq("w1"), eq(MemberOutboxEvent.Status.PENDING),
                eq(1), reason.capture(), any(Instant.class));
        assertEquals(MemberEventOutbox.MAX_LAST_ERROR_CHARS, reason.getValue().length());
    }

    @Test
    void dispatcherForwardsEmptyBatch() {
        MemberEventOutbox outbox = mock(MemberEventOutbox.class);
        when(outbox.dispatchPending()).thenReturn(0);

        new MemberOutboxDispatcher(outbox).dispatchPending();

        verify(outbox).dispatchPending();
    }

    @Test
    void dispatcherForwardsNonEmptyBatch() {
        MemberEventOutbox outbox = mock(MemberEventOutbox.class);
        when(outbox.dispatchPending()).thenReturn(2);

        new MemberOutboxDispatcher(outbox).dispatchPending();

        verify(outbox, org.mockito.Mockito.times(1)).dispatchPending();
    }
}
