package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.domain.AuditEvent;
import ledger.domain.LedgerClock;
import ledger.repository.AuditEventRepository;
import ledger.service.AuditAppendService;
import ledger.service.AuditAppendService.AppendCommand;
import ledger.service.IntegrityVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

// Chain-integrity unit test: writer hash agrees with the verifier (C1),
// startup init gates appends (C2), and races resolve idempotently (H1).
// Plain JUnit 5 + Mockito: no Spring context, no Docker.
class ChainIntegrityTest {

  private static final UUID CORR_ID =
      UUID.fromString("22222222-2222-2222-2222-222222222222");

  private AuditEventRepository events;
  private AuditAppendService service;

  @BeforeEach
  void setUp() {
    events = mock(AuditEventRepository.class);
    when(events.findTopByOrderByLedgerSequenceDesc())
        .thenReturn(Optional.empty());
    service = new AuditAppendService(events, new LedgerClock());
    service.init();
  }

  private static AppendCommand command(final String key) {
    return new AppendCommand(null, 7L, "auth-service", "AUTH_ATTEMPT",
        "user-1", "admin", "church:7", AuditEvent.TargetType.MEMBER, "m-1",
        AuditEvent.Category.AUTH, "AUTH_ATTEMPT", "auth-service", CORR_ID,
        AuditEvent.Outcome.SUCCESS, Instant.parse("2026-01-01T00:00:00Z"), 1,
        key, null, "{\"ok\":true}");
  }

  private static AuditEvent stored(final String key) {
    Instant at = Instant.parse("2026-01-01T00:00:00Z");
    return new AuditEvent(UUID.randomUUID(), at, at, 7L, "auth-service",
        "AUTH_ATTEMPT", "user-1", "admin", "church:7",
        AuditEvent.TargetType.MEMBER, "m-1", AuditEvent.Category.AUTH,
        "AUTH_ATTEMPT", "auth-service", CORR_ID, AuditEvent.Outcome.SUCCESS,
        1, key, null, "{\"ok\":true}", AuditAppendService.GENESIS,
        "stored-hash");
  }

  private void stubSavePassthrough() {
    when(events.findByIdempotencyKey(any())).thenReturn(Optional.empty());
    when(events.findByEventId(any())).thenReturn(Optional.empty());
    when(events.save(any(AuditEvent.class)))
        .thenAnswer(inv -> inv.getArgument(0));
  }

  @Test
  void appendedRowPassesVerification() {
    stubSavePassthrough();

    AuditAppendService.AppendResult result = service.append(command("key-round"));

    assertTrue(result.created());
    IntegrityVerifier.VerificationResult report =
        new IntegrityVerifier().verifyRange(List.of(result.event()));
    assertTrue(report.passed());
    assertEquals(IntegrityVerifier.Status.PASS, report.status());
  }

  @Test
  void saveConflictReturnsStoredWithoutDuplicate() {
    AuditEvent existing = stored("key-race");
    when(events.findByIdempotencyKey("key-race"))
        .thenReturn(Optional.empty(), Optional.of(existing));
    when(events.findByEventId(any())).thenReturn(Optional.empty());
    when(events.save(any(AuditEvent.class)))
        .thenThrow(new DataIntegrityViolationException("uq conflict"));

    AuditAppendService.AppendResult result = service.append(command("key-race"));

    assertFalse(result.created());
    assertEquals(existing, result.event());
  }

  @Test
  void saveConflictWithoutStoredRowRethrows() {
    when(events.findByIdempotencyKey(any())).thenReturn(Optional.empty());
    when(events.findByEventId(any())).thenReturn(Optional.empty());
    when(events.save(any(AuditEvent.class)))
        .thenThrow(new DataIntegrityViolationException("uq conflict"));

    assertThrows(DataIntegrityViolationException.class,
        () -> service.append(command("key-lost")));
  }

  @Test
  void appendWithoutInitRefuses() {
    AuditAppendService fresh =
        new AuditAppendService(events, new LedgerClock());

    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> fresh.append(command("key-cold")));
  }

  @Test
  void initializedServiceChainsDistinctPriors() {
    stubSavePassthrough();

    AuditAppendService.AppendResult first = service.append(command("key-one"));
    AuditAppendService.AppendResult second = service.append(command("key-two"));

    assertTrue(first.created());
    assertTrue(second.created());
    assertEquals(AuditAppendService.GENESIS, first.event().getPriorHash());
    assertEquals(first.event().getEventHash(), second.event().getPriorHash());
    assertNotEquals(first.event().getPriorHash(), second.event().getPriorHash());
    assertEquals(second.event().getEventHash(), service.lastHash());
  }

  @Test
  void initRestoresHeadAndClock() {
    AuditEvent latest = stored("key-latest");
    AuditEventRepository store = mock(AuditEventRepository.class);
    when(store.findTopByOrderByLedgerSequenceDesc())
        .thenReturn(Optional.of(latest));
    LedgerClock clock = new LedgerClock();
    AuditAppendService restarted = new AuditAppendService(store, clock);

    restarted.initializeChain();

    assertEquals("stored-hash", restarted.lastHash());
    assertEquals(latest.getServerTs(), clock.last());
  }
}
