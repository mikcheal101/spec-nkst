package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MemberEventOutboxTest {

    @Mock private MemberOutboxRepository repository;
    @Mock private MemberOutboxLease lease;
    @Mock private MemberEventPublisher eventPublisher;

    private final MeterRegistry meterRegistry = new SimpleMeterRegistry();

    private MemberEventOutbox outbox() {
        return new MemberEventOutbox(repository, lease, eventPublisher, meterRegistry);
    }

    @Test
    void enqueuesAndDispatchesAMemberDeletedEvent() {
        MemberEventOutbox outbox = outbox();
        when(repository.saveAndFlush(any(MemberOutboxEvent.class))).thenAnswer(invocation -> {
            MemberOutboxEvent row = invocation.getArgument(0);
            row.setId(1L);
            return row;
        });

        MemberEventOutbox.Enqueued enqueued = outbox.enqueueMemberDeleted(10L, 4L, "080");

        ArgumentCaptor<MemberOutboxEvent> saved = ArgumentCaptor.forClass(MemberOutboxEvent.class);
        verify(repository).saveAndFlush(saved.capture());
        assertEquals(MemberEventOutbox.DELETED_EVENT_TYPE, saved.getValue().getEventType());
        assertEquals(MemberOutboxEvent.Status.PENDING, saved.getValue().getStatus());

        MemberOutboxEvent claimed = saved.getValue();
        when(lease.claim(eq(1L), any(Instant.class), any(Instant.class), any(String.class)))
                .thenReturn(claimed);

        outbox.dispatch(enqueued.id());

        ArgumentCaptor<MemberDeletedEvent> published = ArgumentCaptor.forClass(MemberDeletedEvent.class);
        verify(eventPublisher).publishMemberDeleted(published.capture());
        assertEquals(10L, published.getValue().getMemberId());
        assertEquals(4L, published.getValue().getUserId());
        assertEquals(enqueued.eventId(), published.getValue().getEventId());
        verify(lease).finalize(eq(1L), any(String.class), eq(MemberOutboxEvent.Status.SENT),
                eq(0), eq(null), any(Instant.class));
    }
}
