package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.repository.AuditEventRepository;
import ledger.service.IdempotencyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.DataIntegrityViolationException;

// Unit test for the global idempotency key guard.
// It proves blank keys reject, absent keys pass, and retries
// return the stored record with zero mutation.
class IdempotencyServiceTest {

  private AuditEventRepository events;
  private IdempotencyService service;

  @BeforeEach
  void setUp() {
    events = Mockito.mock(AuditEventRepository.class);
    service = new IdempotencyService(events);
  }

  @Test
  void nullKeyRejected() {
    ErrorHandler.ValidationFailedException ex =
        assertThrows(ErrorHandler.ValidationFailedException.class, () -> service.lookup(null));
    assertEquals("Idempotency-Key", ex.fieldName());
  }

  @Test
  void emptyKeyRejected() {
    assertThrows(ErrorHandler.ValidationFailedException.class, () -> service.lookup(""));
  }

  @Test
  void blankKeyRejected() {
    assertThrows(ErrorHandler.ValidationFailedException.class, () -> service.lookup("   "));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.findExisting(" \t "));
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> service.requireAbsent(null));
  }

  @Test
  void normalizeTrimsKey() {
    assertEquals("abc-123", service.normalize("  abc-123  "));
  }

  @Test
  void absentKeyFindExistingIsEmpty() {
    when(events.findByIdempotencyKey("k-1")).thenReturn(Optional.empty());

    assertTrue(service.findExisting("k-1").isEmpty());
    assertFalse(service.isDuplicate("k-1"));
  }

  @Test
  void absentKeyLookupIsAllowed() {
    when(events.findByIdempotencyKey("k-1")).thenReturn(Optional.empty());

    IdempotencyService.LookupResult result = service.lookup("k-1");

    assertFalse(result.duplicate());
    assertNull(result.event());
  }

  @Test
  void absentKeyRequireAbsentPasses() {
    when(events.findByIdempotencyKey("k-1")).thenReturn(Optional.empty());

    service.requireAbsent("k-1");

    verify(events).findByIdempotencyKey("k-1");
  }

  @Test
  void presentKeyLookupReturnsStoredDuplicate() {
    AuditEvent stored = event("k-1");
    when(events.findByIdempotencyKey("k-1")).thenReturn(Optional.of(stored));

    IdempotencyService.LookupResult result = service.lookup("k-1");

    assertTrue(result.duplicate());
    assertSame(stored, result.event());
  }

  @Test
  void presentKeyCausesZeroMutation() {
    AuditEvent stored = event("k-1");
    when(events.findByIdempotencyKey("k-1")).thenReturn(Optional.of(stored));

    service.lookup("k-1");

    verify(events, never()).save(any());
  }

  @Test
  void presentKeyIsDuplicate() {
    when(events.findByIdempotencyKey("k-1"))
        .thenReturn(Optional.of(event("k-1")));

    assertTrue(service.isDuplicate("k-1"));
  }

  @Test
  void requireAbsentThrowsKeyConflict() {
    when(events.findByIdempotencyKey("k-1"))
        .thenReturn(Optional.of(event("k-1")));

    assertThrows(ErrorHandler.KeyConflictException.class,
        () -> service.requireAbsent("k-1"));
    verify(events, never()).save(any());
  }

  @Test
  void resolveRaceReturnsStored() {
    AuditEvent stored = event("k-1");
    when(events.findByIdempotencyKey("k-1")).thenReturn(Optional.of(stored));

    AuditEvent resolved =
        service.resolveRace("k-1", new DataIntegrityViolationException("conflict"));

    assertSame(stored, resolved);
  }

  @Test
  void resolveRaceRethrowsWhenAbsent() {
    DataIntegrityViolationException conflict =
        new DataIntegrityViolationException("conflict");
    when(events.findByIdempotencyKey("k-1")).thenReturn(Optional.empty());

    assertSame(conflict, assertThrows(DataIntegrityViolationException.class,
        () -> service.resolveRace("k-1", conflict)));
  }

  private static AuditEvent event(String key) {
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    return new AuditEvent(UUID.randomUUID(), now, now, 7L, "producer",
        "MEMBER_CREATED", "actor-1", "ADMIN", "church:7",
        AuditEvent.TargetType.MEMBER, "m-1", AuditEvent.Category.DOMAIN,
        "CREATE", "member-service", UUID.randomUUID(),
        AuditEvent.Outcome.SUCCESS, 1, key, "{}", "{}", "GENESIS", "h-1");
  }
}
