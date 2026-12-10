package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ledger.domain.AuditEvent;
import ledger.domain.AuditEvent.Category;
import ledger.domain.AuditEvent.Outcome;
import ledger.domain.AuditEvent.TargetType;
import ledger.service.IntegrityVerifier;
import ledger.service.IntegrityVerifier.LedgerReader;
import ledger.service.IntegrityVerifier.Status;
import ledger.service.IntegrityVerifier.VerificationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test for the hash-chain verifier. It proves FR-007 and FR-008.
// It detects each missing, altered, and reordered record. It reports
// the first failed event identifier and PASS or FAIL for each range.
@ExtendWith(MockitoExtension.class)
class IntegrityVerifierTest {

  // Genesis prior. It mirrors the writer genesis hash in IntegrityVerifier.
  private static final String GENESIS = "GENESIS";

  @Mock
  private LedgerReader reader;

  private IntegrityVerifier verifier;

  private List<UUID> ids;

  private List<AuditEvent> chain;

  @BeforeEach
  void setUp() {
    verifier = new IntegrityVerifier();
    verifier.setLedgerReader(reader);
    ids = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    chain = intactChain();
  }

  @Test
  void intactChainPasses() {
    VerificationResult result = verifier.verifyRange(chain);

    assertTrue(result.passed());
    assertEquals(Status.PASS, result.status());
    assertNull(result.firstFailedEventId());
  }

  @Test
  void alteredRecordFailsAtAlteredId() {
    AuditEvent middle = chain.get(1);
    AuditEvent altered = event(middle.getEventId(), "{\"seq\":99}",
        middle.getPriorHash(), middle.getEventHash());
    List<AuditEvent> tampered = List.of(chain.get(0), altered, chain.get(2));

    VerificationResult result = verifier.verifyRange(tampered);

    assertFalse(result.passed());
    assertEquals(Status.FAIL, result.status());
    assertEquals(middle.getEventId(), result.firstFailedEventId());
  }

  @Test
  void missingRecordFailsAtNextId() {
    List<AuditEvent> gapped = new ArrayList<>(chain);
    gapped.remove(1);

    VerificationResult result = verifier.verifyRange(gapped);

    assertFalse(result.passed());
    assertEquals(Status.FAIL, result.status());
    assertEquals(chain.get(2).getEventId(), result.firstFailedEventId());
  }

  @Test
  void reorderedRecordsFailAtFirstOutOfOrderId() {
    List<AuditEvent> reordered = List.of(chain.get(0), chain.get(2), chain.get(1));

    VerificationResult result = verifier.verifyRange(reordered);

    assertFalse(result.passed());
    assertEquals(Status.FAIL, result.status());
    assertEquals(chain.get(2).getEventId(), result.firstFailedEventId());
  }

  @Test
  void wrongGenesisFailsAtFirstId() {
    AuditEvent first = chain.get(0);
    AuditEvent forged = event(first.getEventId(), first.getAfterJson(),
        "WRONG", first.getEventHash());

    VerificationResult result = verifier.verifyRange(
        List.of(forged, chain.get(1), chain.get(2)));

    assertFalse(result.passed());
    assertEquals(first.getEventId(), result.firstFailedEventId());
  }

  @Test
  void chainHashIsDeterministicAndSensitive() {
    AuditEvent draft = event(ids.get(0), "{}", GENESIS, null);

    String first = IntegrityVerifier.chainHash(GENESIS, draft);

    assertEquals(first, IntegrityVerifier.chainHash(GENESIS, draft));
    assertNotEquals(first, IntegrityVerifier.chainHash(GENESIS,
        event(ids.get(0), "{\"x\":1}", GENESIS, null)));
    assertNotEquals(first, IntegrityVerifier.chainHash(first, draft));
  }

  @Test
  void scheduledRunReportsPassForIntactRange() {
    when(reader.readFromSequenceOrdered(eq(0L), anyInt())).thenReturn(chain);

    verifier.verifyLatest();

    verify(reader).readFromSequenceOrdered(eq(0L), anyInt());
    VerificationResult last = verifier.lastResult();
    assertTrue(last.passed());
    assertEquals(Status.PASS, last.status());
    assertNull(last.firstFailedEventId());
  }

  @Test
  void scheduledRunReportsFirstFailedId() {
    AuditEvent middle = chain.get(1);
    AuditEvent altered = event(middle.getEventId(), "{\"seq\":99}",
        middle.getPriorHash(), middle.getEventHash());
    when(reader.readFromSequenceOrdered(eq(0L), anyInt()))
        .thenReturn(List.of(chain.get(0), altered, chain.get(2)));

    verifier.verifyLatest();

    VerificationResult last = verifier.lastResult();
    assertFalse(last.passed());
    assertEquals(Status.FAIL, last.status());
    assertEquals(middle.getEventId(), last.firstFailedEventId());
  }

  @Test
  void emptyRangePasses() {
    VerificationResult result = verifier.verifyRange(List.of());

    assertTrue(result.passed());
    assertEquals(Status.PASS, result.status());
    assertNull(result.firstFailedEventId());
  }

  private List<AuditEvent> intactChain() {
    List<AuditEvent> events = new ArrayList<>();
    String prior = GENESIS;
    for (int index = 0; index < ids.size(); index++) {
      UUID id = ids.get(index);
      String payload = "{\"seq\":" + index + "}";
      String hash = IntegrityVerifier.chainHash(prior, event(id, payload, prior, null));
      events.add(event(id, payload, prior, hash));
      prior = hash;
    }
    return events;
  }

  private AuditEvent event(UUID id, String payload, String prior, String hash) {
    Instant at = Instant.parse("2026-12-09T10:00:00Z");
    return new AuditEvent(id, at, at, 7L, "member-service", "AUTH_ATTEMPT",
        "actor-1", "CHURCH_ADMIN", "CHURCH:7",
        TargetType.MEMBER, "member-1", Category.SECURITY, "AUTH_ATTEMPT",
        "member-service", id, Outcome.SUCCESS, 1, "key-" + id,
        "{}", payload, prior, hash);
  }
}
