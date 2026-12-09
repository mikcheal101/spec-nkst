package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
class CovPushAdminScopeRound4OutboxTest {

    @Mock
    private ChurchAdminOutboxRepository outboxRepository;

    @Mock
    private ChurchAdminEventPublisher eventPublisher;

    @Mock
    private ChurchAdminEventOutbox relayOutbox;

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
    void enqueue_rejectsNullMemberId() {
        assertThrows(IllegalArgumentException.class,
                () -> outbox.enqueueChurchAdminUpdated(true, 2L, null));
        verifyNoInteractions(outboxRepository);
    }

    @Test
    void enqueue_rejectsRowWithoutPersistedId() {
        when(outboxRepository.saveAndFlush(any(ChurchAdminOutboxEvent.class)))
                .thenAnswer(invocation -> invocation.getArgument(0))
                .thenAnswer(invocation -> null);

        assertThrows(IllegalStateException.class,
                () -> outbox.enqueueChurchAdminUpdated(true, 2L, 100L));
        assertThrows(IllegalStateException.class,
                () -> outbox.enqueueChurchAdminUpdated(true, 2L, 100L));
    }

    @Test
    void dispatch_ignoresNullEventId() {
        outbox.dispatch(null);

        verifyNoInteractions(lease, eventPublisher);
    }

    @Test
    void dispatch_recordsConflictWhenSentAckLosesLease() {
        when(lease.claim(eq(55L), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(claimedRow(Status.PENDING, 0, "worker-1"));
        when(lease.finalize(eq(55L), eq("worker-1"), eq(Status.SENT), eq(0), eq(null),
                any(Instant.class))).thenReturn(false);

        outbox.dispatch(55L);

        verify(eventPublisher).publishChurchAdminUpdated(any());
        assertEquals(1, count(ChurchAdminEventOutbox.METRIC_CLAIM_CONFLICT));
        assertEquals(0, count(ChurchAdminEventOutbox.METRIC_STALE_RECLAIMED));
    }

    @Test
    void dispatch_truncatesOversizedBrokerError() {
        when(lease.claim(eq(55L), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(claimedRow(Status.PENDING, 0, "worker-1"));
        doThrow(new IllegalStateException("E".repeat(600))).when(eventPublisher)
                .publishChurchAdminUpdated(any());

        outbox.dispatch(55L);

        ArgumentCaptor<String> error = ArgumentCaptor.forClass(String.class);
        verify(lease).finalize(eq(55L), eq("worker-1"), eq(Status.PENDING), eq(1),
                error.capture(), any(Instant.class));
        assertEquals(512, error.getValue().length());
        assertEquals("E".repeat(512), error.getValue());
    }

    @Test
    void dispatch_fallsBackToExceptionNameForBlankOrNullBrokerError() {
        when(lease.claim(eq(55L), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(claimedRow(Status.PENDING, 0, "worker-1"));
        doThrow(new IllegalStateException("   "))
                .doThrow(new IllegalStateException((String) null))
                .when(eventPublisher).publishChurchAdminUpdated(any());

        outbox.dispatch(55L);
        outbox.dispatch(55L);

        ArgumentCaptor<String> error = ArgumentCaptor.forClass(String.class);
        verify(lease, times(2)).finalize(eq(55L), eq("worker-1"),
                eq(Status.PENDING), eq(1), error.capture(), any(Instant.class));
        assertEquals(List.of("IllegalStateException", "IllegalStateException"), error.getAllValues());
    }

    @Test
    void dispatchPending_delegatesToOutboxRelay() {
        ChurchAdminOutboxDispatcher dispatcher = new ChurchAdminOutboxDispatcher(relayOutbox);
        when(relayOutbox.dispatchPending()).thenReturn(2);

        dispatcher.dispatchPending();

        verify(relayOutbox).dispatchPending();
    }

    @Test
    void dispatchPending_skipsLogWhenNothingRetried() {
        ChurchAdminOutboxDispatcher dispatcher = new ChurchAdminOutboxDispatcher(relayOutbox);
        when(relayOutbox.dispatchPending()).thenReturn(0);

        dispatcher.dispatchPending();

        verify(relayOutbox).dispatchPending();
    }

    private ChurchAdminOutboxEvent claimedRow(Status status, int attempts, String claimedBy) {
        return ChurchAdminOutboxEvent.builder()
                .id(55L).eventType("CHURCH_ADMIN_UPDATED").churchId(2L).memberId(100L)
                .activate(true).status(status).attempts(attempts)
                .claimedAt(Instant.now()).claimedBy(claimedBy).build();
    }

    private double count(String metricName) {
        Counter counter = meterRegistry.find(metricName).counter();
        return counter == null ? 0 : counter.count();
    }
}
