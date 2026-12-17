package com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.churchmanagement.member.tier.MemberTierChangedEvent;
import com.mikkytrionze.member.application.dto.MemberDeletedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * T081 coverage push (in-scope only): fail-closed branch coverage for
 * {@link MemberEventOutbox} — enqueue validation, lease claiming, terminal vs
 * retryable dispatch outcomes, error truncation, and the fail-safe defaults.
 */
@ExtendWith(MockitoExtension.class)
class CovPushOutboxBranchTest {

    @Mock private MemberOutboxRepository repository;
    @Mock private MemberOutboxLease lease;
    @Mock private MemberEventPublisher eventPublisher;

    private final MeterRegistry meterRegistry = new SimpleMeterRegistry();

    private MemberEventOutbox outbox() {
        return new MemberEventOutbox(repository, lease, eventPublisher, meterRegistry);
    }

    private void stubSaveWithId(long id) {
        when(repository.saveAndFlush(any(MemberOutboxEvent.class))).thenAnswer(inv -> {
            MemberOutboxEvent row = inv.getArgument(0);
            row.setId(id);
            return row;
        });
    }

    @Test
    void enqueueRequiresMemberIdOnEveryEventType() {
        assertThrows(IllegalArgumentException.class, () -> outbox().enqueueMemberCreated(null, "u", List.of()));
        assertThrows(IllegalArgumentException.class, () -> outbox().enqueueMemberDeleted(null, 1L, "u"));
        assertThrows(IllegalArgumentException.class,
                () -> outbox().enqueueTierChanged(null, MemberTierChangedEvent.builder().build()));
    }

    @Test
    void enqueueMemberCreatedPersistsPendingRow() {
        stubSaveWithId(11L);

        MemberEventOutbox.Enqueued enqueued = outbox().enqueueMemberCreated(10L, "ada", List.of("MEMBER_BAPTISED"));

        ArgumentCaptor<MemberOutboxEvent> saved = ArgumentCaptor.forClass(MemberOutboxEvent.class);
        verify(repository).saveAndFlush(saved.capture());
        assertEquals(MemberEventOutbox.EVENT_TYPE, saved.getValue().getEventType());
        assertEquals(MemberOutboxEvent.Status.PENDING, saved.getValue().getStatus());
        assertEquals(0, saved.getValue().getAttempts());
        assertEquals(11L, enqueued.id());
        assertEquals(saved.getValue().getEventId(), enqueued.eventId());
        assertFalse(enqueued.eventId().isBlank());
    }

    @Test
    void enqueueTierChangedPreservesOrGeneratesEventId() {
        stubSaveWithId(12L);

        MemberEventOutbox.Enqueued withId = outbox().enqueueTierChanged(5L,
                MemberTierChangedEvent.builder().eventId("tier-evt-1").memberId(5L).churchId(7L)
                        .beforeTier("STANDARD_MEMBER").afterTier("VERIFIED_COMMUNICANT")
                        .version(2L).build());
        assertEquals("tier-evt-1", withId.eventId());

        MemberEventOutbox.Enqueued generated = outbox().enqueueTierChanged(5L,
                MemberTierChangedEvent.builder().memberId(5L).churchId(7L)
                        .beforeTier("STANDARD_MEMBER").afterTier("VERIFIED_COMMUNICANT")
                        .version(3L).build());
        assertFalse(generated.eventId().isBlank());
        assertNotEquals(withId.eventId(), generated.eventId());
    }

    @Test
    void createdAndTierEventsDispatchThroughClaim() {
        stubSaveWithId(13L);
        MemberEventOutbox.Enqueued enqueued = outbox().enqueueMemberCreated(10L, "ada", List.of("R"));
        MemberOutboxEvent claimed = repositoryCapture();
        when(lease.claim(eq(13L), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(claimed);

        outbox().dispatch(13L);

        verify(eventPublisher).publishMemberCreated(any());
        verify(lease).finalize(eq(13L), anyString(), eq(MemberOutboxEvent.Status.SENT),
                eq(0), isNull(), any(Instant.class));

        stubSaveWithId(14L);
        MemberEventOutbox.Enqueued tier = outbox().enqueueTierChanged(5L,
                MemberTierChangedEvent.builder().memberId(5L).churchId(7L)
                        .beforeTier("STANDARD_MEMBER").afterTier("VERIFIED_COMMUNICANT")
                        .version(2L).build());
        MemberOutboxEvent tierClaimed = repositoryCapture();
        when(lease.claim(eq(14L), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(tierClaimed);

        outbox().dispatch(tier.id());

        ArgumentCaptor<MemberTierChangedEvent> published =
                ArgumentCaptor.forClass(MemberTierChangedEvent.class);
        verify(eventPublisher).publishTierChanged(published.capture());
        assertEquals(5L, published.getValue().getMemberId());
        assertEquals("VERIFIED_COMMUNICANT", published.getValue().getAfterTier());
        assertFalse(tier.eventId().isBlank());
        assertNotEquals(enqueued.eventId(), tier.eventId());
    }

    private MemberOutboxEvent savedRow;

    private MemberOutboxEvent repositoryCapture() {
        ArgumentCaptor<MemberOutboxEvent> saved = ArgumentCaptor.forClass(MemberOutboxEvent.class);
        verify(repository, atLeastOnce()).saveAndFlush(saved.capture());
        savedRow = saved.getAllValues().get(saved.getAllValues().size() - 1);
        return savedRow;
    }

    @Test
    void dispatchIgnoresNullAndUnclaimedRows() {
        outbox().dispatch(null);
        verifyNoInteractions(lease);

        when(lease.claim(eq(21L), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(null);
        outbox().dispatch(21L);
        verify(eventPublisher, never()).publishMemberCreated(any());
        verify(eventPublisher, never()).publishMemberDeleted(any());
        verify(eventPublisher, never()).publishTierChanged(any());
    }

    @Test
    void dispatchPendingReturnsClaimedCount() {
        when(lease.claimBatch(anyInt(), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(List.of());
        assertEquals(0, outbox().dispatchPending());

        stubSaveWithId(15L);
        outbox().enqueueMemberDeleted(10L, 4L, "080");
        MemberOutboxEvent claimed = repositoryCapture();
        when(lease.claimBatch(anyInt(), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(List.of(claimed));

        assertEquals(1, outbox().dispatchPending());
        verify(eventPublisher).publishMemberDeleted(any(MemberDeletedEvent.class));
    }

    @Test
    void poisonPayloadFailsTerminallyAfterMaxAttempts() {
        MemberOutboxEvent poison = MemberOutboxEvent.builder()
                .id(31L).eventId("e-31").eventType(MemberEventOutbox.EVENT_TYPE)
                .memberId(10L).payload("not-json{").status(MemberOutboxEvent.Status.PENDING)
                .attempts(4).createdAt(Instant.now()).build();
        when(lease.claim(eq(31L), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(poison);

        outbox().dispatch(31L);

        verify(lease).finalize(eq(31L), anyString(), eq(MemberOutboxEvent.Status.FAILED),
                eq(5), anyString(), any(Instant.class));
        verify(eventPublisher, never()).publishMemberCreated(any());
        assertEquals(1.0, meterRegistry.counter("member.outbox.dispatch.failure").count());
    }

    @Test
    void transientFailureRetriesWithIncrementedAttempts() {
        MemberOutboxEvent poison = MemberOutboxEvent.builder()
                .id(32L).eventId("e-32").eventType(MemberEventOutbox.EVENT_TYPE)
                .memberId(10L).payload("not-json{").status(MemberOutboxEvent.Status.PENDING)
                .attempts(null).createdAt(Instant.now()).build();
        when(lease.claim(eq(32L), any(Instant.class), any(Instant.class), anyString()))
                .thenReturn(poison);

        outbox().dispatch(32L);

        verify(lease).finalize(eq(32L), anyString(), eq(MemberOutboxEvent.Status.PENDING),
                eq(1), anyString(), any(Instant.class));
    }

    @Test
    void cancelIsNoOpForNullAndTruncatesLongReasons() {
        outbox().cancel(null, "reason");
        verifyNoInteractions(repository);

        MemberOutboxEvent row = MemberOutboxEvent.builder()
                .id(41L).eventId("e-41").eventType(MemberEventOutbox.EVENT_TYPE)
                .memberId(10L).payload("{}").status(MemberOutboxEvent.Status.PENDING)
                .attempts(0).createdAt(Instant.now()).build();
        when(repository.findById(41L)).thenReturn(Optional.of(row));

        outbox().cancel(41L, "x".repeat(600));

        ArgumentCaptor<MemberOutboxEvent> saved = ArgumentCaptor.forClass(MemberOutboxEvent.class);
        verify(repository).save(saved.capture());
        assertEquals(MemberOutboxEvent.Status.FAILED, saved.getValue().getStatus());
        assertEquals(MemberEventOutbox.MAX_LAST_ERROR_CHARS, saved.getValue().getLastError().length());

        outbox().cancel(41L, null);
        verify(repository, times(2)).save(saved.capture());
        assertEquals("cancelled", saved.getValue().getLastError());
    }

    @Test
    void failSafeDefaultsClampToOne() throws Exception {
        MemberEventOutbox target = outbox();
        target.setStaleLeaseMs(0);
        target.setBatchSize(-5);

        assertEquals(1L, field(target, "staleLeaseMs"));
        assertEquals(1, field(target, "batchSize"));

        target.setStaleLeaseMs(5_000L);
        target.setBatchSize(25);
        assertEquals(5_000L, field(target, "staleLeaseMs"));
        assertEquals(25, field(target, "batchSize"));
    }

    private static Object field(Object target, String name) throws Exception {
        Field field = MemberEventOutbox.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
