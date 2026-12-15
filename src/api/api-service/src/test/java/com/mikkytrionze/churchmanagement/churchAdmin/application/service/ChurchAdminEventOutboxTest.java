package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchAdmin.application.dto.ChurchAdminUpdatedEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.gateway.ChurchAdminEventPublisher;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent.Status;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.ChurchAdminOutboxRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ChurchAdminEventOutboxTest {

    @Mock
    private ChurchAdminOutboxRepository outboxRepository;

    @Mock
    private ChurchAdminEventPublisher eventPublisher;

    @Mock
    private ChurchAdminOutboxLease lease;

    private SimpleMeterRegistry meterRegistry;
    private ChurchAdminEventOutbox outbox;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        outbox = new ChurchAdminEventOutbox(outboxRepository, eventPublisher, lease, meterRegistry);
        ReflectionTestUtils.setField(outbox, "workerId", "worker-1");
        ReflectionTestUtils.setField(outbox, "staleLeaseMs", 60_000L);
        ReflectionTestUtils.setField(outbox, "batchSize", 100);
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
        assertEquals(Status.PENDING, saved.getStatus());
        assertEquals(0, saved.getAttempts());
        assertNotNull(saved.getCreatedAt());
    }

    @Test
    void dispatch_claimsPublishesWithEventIdAndFinalizesSent() {
        ChurchAdminOutboxEvent row = claimedRow(Status.PENDING, 0, "worker-1");
        when(lease.claim(eq(55L), any(Instant.class), any(Instant.class), anyString())).thenReturn(row);

        outbox.dispatch(55L);

        verify(eventPublisher).publishChurchAdminUpdated(argThat(event ->
                event.getActivate()
                        && event.getChurchId().equals(2L)
                        && event.getMemberId().equals(100L)
                        && "55".equals(event.getEventId())));
        verify(lease).finalize(eq(55L), eq("worker-1"), eq(Status.SENT), eq(0), eq(null), any(Instant.class));
        assertEquals(0, count(ChurchAdminEventOutbox.METRIC_STALE_RECLAIMED));
    }

    @Test
    void dispatch_treatsNullAttemptsAsZero() {
        ChurchAdminOutboxEvent row = claimedRow(Status.PENDING, 0, "worker-1");
        row.setAttempts(null);
        when(lease.claim(eq(55L), any(Instant.class), any(Instant.class), anyString())).thenReturn(row);

        outbox.dispatch(55L);

        verify(eventPublisher).publishChurchAdminUpdated(any(ChurchAdminUpdatedEvent.class));
        verify(lease).finalize(eq(55L), eq("worker-1"), eq(Status.SENT), eq(0), eq(null), any(Instant.class));
        assertEquals(0, count(ChurchAdminEventOutbox.METRIC_STALE_RECLAIMED));
    }

    @Test
    void dispatch_whenClaimIsLostDoesNotPublishAndRecordsConflict() {
        when(lease.claim(eq(55L), any(Instant.class), any(Instant.class), anyString())).thenReturn(null);

        outbox.dispatch(55L);

        verifyNoInteractions(eventPublisher);
        verify(lease, never()).finalize(anyLong(), anyString(), any(Status.class), anyInt(), anyString(), any(Instant.class));
        assertEquals(1, count(ChurchAdminEventOutbox.METRIC_CLAIM_CONFLICT));
    }

    @Test
    void dispatch_publishFailureReturnsRowToPendingWithIncrementedAttempts() {
        ChurchAdminOutboxEvent row = claimedRow(Status.PENDING, 0, "worker-1");
        when(lease.claim(eq(55L), any(Instant.class), any(Instant.class), anyString())).thenReturn(row);
        doThrow(new IllegalStateException("broker down")).when(eventPublisher)
                .publishChurchAdminUpdated(any(ChurchAdminUpdatedEvent.class));

        outbox.dispatch(55L);

        verify(lease).finalize(eq(55L), eq("worker-1"), eq(Status.PENDING), eq(1), eq("broker down"), any(Instant.class));
        assertEquals(1, count(ChurchAdminEventOutbox.METRIC_DISPATCH_FAILURE));
        assertEquals(0, count(ChurchAdminEventOutbox.METRIC_TERMINAL_FAILURE));
    }

    @Test
    void dispatch_reclaimsStaleInProgressLeaseAndPublishesExactlyOnce() {
        ChurchAdminOutboxEvent row = claimedRow(Status.IN_PROGRESS, 1, "dead-worker");
        row.setClaimedAt(Instant.now().minusSeconds(120));
        when(lease.claim(eq(55L), any(Instant.class), any(Instant.class), anyString())).thenReturn(row);

        outbox.dispatch(55L);

        verify(eventPublisher).publishChurchAdminUpdated(any(ChurchAdminUpdatedEvent.class));
        verify(lease).finalize(eq(55L), eq("worker-1"), eq(Status.SENT), eq(1), eq(null), any(Instant.class));
        assertEquals(1, count(ChurchAdminEventOutbox.METRIC_STALE_RECLAIMED));
    }

    @Test
    void dispatch_atMaxAttemptsMarksRowFailedWithMetrics() {
        ChurchAdminOutboxEvent row = claimedRow(Status.PENDING, ChurchAdminEventOutbox.MAX_ATTEMPTS - 1, "worker-1");
        when(lease.claim(eq(55L), any(Instant.class), any(Instant.class), anyString())).thenReturn(row);
        doThrow(new IllegalStateException("broker down")).when(eventPublisher)
                .publishChurchAdminUpdated(any(ChurchAdminUpdatedEvent.class));

        outbox.dispatch(55L);

        verify(lease).finalize(eq(55L), eq("worker-1"), eq(Status.FAILED), eq(ChurchAdminEventOutbox.MAX_ATTEMPTS),
                eq("broker down"), any(Instant.class));
        assertEquals(1, count(ChurchAdminEventOutbox.METRIC_TERMINAL_FAILURE));
    }

    @Test
    void dispatchPending_claimsOnlyOncePerRowAndReturnsClaimCount() {
        ChurchAdminOutboxEvent row = claimedRow(Status.PENDING, 0, "worker-1");
        when(lease.claimBatch(eq(100), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(List.of(row));

        int claimed = outbox.dispatchPending();

        assertEquals(1, claimed);
        verify(eventPublisher).publishChurchAdminUpdated(any(ChurchAdminUpdatedEvent.class));
        verify(lease).finalize(eq(55L), eq("worker-1"), eq(Status.SENT), eq(0), eq(null), any(Instant.class));
    }

    private ChurchAdminOutboxEvent claimedRow(Status status, int attempts, String claimedBy) {
        return ChurchAdminOutboxEvent.builder()
                .id(55L)
                .eventType("CHURCH_ADMIN_UPDATED")
                .churchId(2L)
                .memberId(100L)
                .activate(true)
                .status(status)
                .attempts(attempts)
                .claimedAt(Instant.now())
                .claimedBy(claimedBy)
                .build();
    }

    private double count(String metricName) {
        Counter counter = meterRegistry.find(metricName).counter();
        return counter == null ? 0 : counter.count();
    }
}
