package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.gateway.ChurchAdminEventPublisher;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.ChurchAdminOutboxRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ChurchAdminEventOutboxTest {

    @Mock
    private ChurchAdminOutboxRepository outboxRepository;

    @Mock
    private ChurchAdminEventPublisher eventPublisher;

    private ChurchAdminEventOutbox outbox;

    @BeforeEach
    void setUp() {
        outbox = new ChurchAdminEventOutbox(outboxRepository, eventPublisher);
    }

    @Test
    void enqueue_persistsPendingRoleEventInsideCurrentTransaction() {
        when(outboxRepository.saveAndFlush(any(ChurchAdminOutboxEvent.class))).thenAnswer(invocation -> {
            ChurchAdminOutboxEvent row = invocation.getArgument(0);
            row.setId(55L);
            return row;
        });

        Long id = outbox.enqueueChurchAdminUpdated(true, 2L, 100L);

        assertEquals(55L, id);
        ArgumentCaptor<ChurchAdminOutboxEvent> captor = ArgumentCaptor.forClass(ChurchAdminOutboxEvent.class);
        verify(outboxRepository).saveAndFlush(captor.capture());
        ChurchAdminOutboxEvent saved = captor.getValue();
        assertEquals("CHURCH_ADMIN_UPDATED", saved.getEventType());
        assertEquals(2L, saved.getChurchId());
        assertEquals(100L, saved.getMemberId());
        assertEquals(Boolean.TRUE, saved.getActivate());
        assertEquals(ChurchAdminOutboxEvent.Status.PENDING, saved.getStatus());
        assertEquals(0, saved.getAttempts());
        assertNotNull(saved.getCreatedAt());
    }

    @Test
    void dispatch_publishesRoleEventAndMarksOutboxSent() {
        ChurchAdminOutboxEvent row = pendingRow();
        when(outboxRepository.findById(55L)).thenReturn(Optional.of(row));

        outbox.dispatch(55L);

        verify(eventPublisher).publishChurchAdminUpdated(argThat(event ->
                event.getActivate() && event.getChurchId().equals(2L) && event.getMemberId().equals(100L)));
        assertEquals(ChurchAdminOutboxEvent.Status.SENT, row.getStatus());
        assertNotNull(row.getSentAt());
        assertNull(row.getLastError());
        verify(outboxRepository).save(row);
    }

    @Test
    void dispatch_publishFailureLeavesExactPendingStateForRetry() {
        ChurchAdminOutboxEvent row = pendingRow();
        when(outboxRepository.findById(55L)).thenReturn(Optional.of(row));
        doThrow(new IllegalStateException("broker down")).when(eventPublisher)
                .publishChurchAdminUpdated(any(ChurchAdminUpdatedEvent.class));

        outbox.dispatch(55L);

        assertEquals(ChurchAdminOutboxEvent.Status.PENDING, row.getStatus());
        assertEquals(1, row.getAttempts());
        assertEquals("broker down", row.getLastError());
        assertNull(row.getSentAt());
        verify(outboxRepository).save(row);
    }

    private ChurchAdminOutboxEvent pendingRow() {
        return ChurchAdminOutboxEvent.builder()
                .id(55L)
                .eventType("CHURCH_ADMIN_UPDATED")
                .churchId(2L)
                .memberId(100L)
                .activate(true)
                .status(ChurchAdminOutboxEvent.Status.PENDING)
                .attempts(0)
                .build();
    }
}
