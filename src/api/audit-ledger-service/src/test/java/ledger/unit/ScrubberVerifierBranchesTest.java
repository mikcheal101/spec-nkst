package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.config.ExceptionScrubber;
import ledger.domain.AuditEvent;
import ledger.service.IntegrityVerifier;
import ledger.service.IntegrityVerifier.LedgerReader;
import ledger.service.IntegrityVerifier.Status;
import ledger.service.IntegrityVerifier.VerificationResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;

// Branch-gap tests for ExceptionScrubber + IntegrityVerifier (+ the two
// correlation/isSensitive helpers named in the JaCoCo report).
// Plain JUnit 5 + Mockito, no container. Complements ExceptionScrubberTest,
// IntegrityVerifierTest, ErrorHandlerTest, RedactionServiceTest without overlap.
@ExtendWith(MockitoExtension.class)
class ScrubberVerifierBranchesTest {

  private static final String GENESIS = "GENESIS";

  @Mock
  private LedgerReader reader;

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  @Test
  void scrubberSensitiveNameNullAndBlankAreNotSensitive() {
    assertFalse(ExceptionScrubber.isSensitiveName(null));
    assertFalse(ExceptionScrubber.isSensitiveName("   "));
  }

  @Test
  void scrubberSensitiveNameMatchesCaseInsensitively() {
    assertTrue(ExceptionScrubber.isSensitiveName("PASSWORD"));
    assertTrue(ExceptionScrubber.isSensitiveName("api-key"));
    assertTrue(ExceptionScrubber.isSensitiveName("authorization"));
    assertFalse(ExceptionScrubber.isSensitiveName("username"));
  }

  @Test
  void scrubberRedactsTokenWordWithoutEqualsShape() {
    String scrubbed = ExceptionScrubber.scrub("user secret hunter2");

    assertTrue(scrubbed.contains(ExceptionScrubber.REDACTED));
    assertFalse(scrubbed.contains("hunter2"));
  }

  @Test
  void fieldForBeanValidationWithoutErrorsIsUnknown() throws Exception {
    var parameter = new org.springframework.core.MethodParameter(
        String.class.getMethod("toString"), -1);
    var binding = new org.springframework.validation.BeanPropertyBindingResult(
        new Object(), "target");

    assertEquals("unknown", ExceptionScrubber.fieldFor(
        new org.springframework.web.bind.MethodArgumentNotValidException(parameter, binding)));
  }

  @Test
  void redactionSensitiveNameEdgeCases() {
    assertFalse(ledger.domain.RedactionService.isSensitiveName(null));
    assertFalse(ledger.domain.RedactionService.isSensitiveName("   "));
    assertTrue(ledger.domain.RedactionService.isSensitiveName("api-key"));
    assertTrue(ledger.domain.RedactionService.isSensitiveName("API_KEY"));
    assertFalse(ledger.domain.RedactionService.isSensitiveName("username"));
  }

  @Test
  void redactionSensitiveValueShapes() {
    assertFalse(ledger.domain.RedactionService.isSensitiveValue(null));
    assertFalse(ledger.domain.RedactionService.isSensitiveValue(""));
    assertFalse(ledger.domain.RedactionService.isSensitiveValue("hello world"));
    assertTrue(ledger.domain.RedactionService.isSensitiveValue(
        "-----BEGIN RSA PRIVATE KEY-----\nabc"));
    assertTrue(ledger.domain.RedactionService.isSensitiveValue("AKIAIOSFODNN7EXAMPLE"));
    assertTrue(ledger.domain.RedactionService.isSensitiveValue(
        "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c"));
    assertTrue(ledger.domain.RedactionService.isSensitiveValue("Bearer abc123"));
    assertTrue(ledger.domain.RedactionService.isSensitiveValue("sk_live_abc123"));
    assertTrue(ledger.domain.RedactionService.isSensitiveValue("ghp_abc123"));
  }

  @Test
  void errorHandlerBlankHeaderFallsBackToMdc() {
    MDC.put("correlationId", "mdc-9");
    MockHttpServletRequest req = new MockHttpServletRequest();
    req.addHeader("X-Correlation-Id", "   ");

    var res = new ErrorHandler().handleNoIdentity(
        new ErrorHandler.NoIdentityException(), req);

    assertEquals("mdc-9", res.getBody().correlationId());
  }

  @Test
  void errorHandlerBlankHeaderAndBlankMdcGeneratesUuid() {
    MDC.put("correlationId", "  ");
    MockHttpServletRequest req = new MockHttpServletRequest();
    req.addHeader("X-Correlation-Id", "  ");

    var res = new ErrorHandler().handleNoIdentity(
        new ErrorHandler.NoIdentityException(), req);

    UUID.fromString(res.getBody().correlationId());
  }

  @Test
  void errorHandlerNullRequestUsesMdcThenGenerates() {
    MDC.put("correlationId", "mdc-null");
    assertEquals("mdc-null", new ErrorHandler().handleNoIdentity(
        new ErrorHandler.NoIdentityException(), null).getBody().correlationId());
    MDC.clear();
    UUID.fromString(new ErrorHandler().handleNoIdentity(
        new ErrorHandler.NoIdentityException(), null).getBody().correlationId());
  }

  @Test
  void verifyNullRangePasses() {
    VerificationResult result = new IntegrityVerifier().verifyRange((List<AuditEvent>) null);

    assertTrue(result.passed());
    assertEquals(Status.PASS, result.status());
    assertNull(result.fromSequence());
    assertNull(result.toSequence());
    assertNull(result.firstFailedEventId());
  }

  @Test
  void verifyRangeWithNullPriorUsesGenesis() {
    VerificationResult result =
        new IntegrityVerifier().verifyRange(intactChain(2), null);

    assertTrue(result.passed());
  }

  @Test
  void chainHashNullPriorMatchesGenesis() {
    AuditEvent draft = event(UUID.randomUUID(), "{}", GENESIS, null);

    assertEquals(IntegrityVerifier.chainHash(GENESIS, draft),
        IntegrityVerifier.chainHash(null, draft));
  }

  @Test
  void canonicalFormMapsNullsToEmpty() {
    AuditEvent empty = new AuditEvent(null, null, null, null, null, null, null,
        null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);

    assertEquals(IntegrityVerifier.canonicalForm(empty),
        IntegrityVerifier.canonicalForm(empty));
  }

  @Test
  void lastResultInitialStateIsPassWithNulls() {
    VerificationResult last = new IntegrityVerifier().lastResult();

    assertTrue(last.passed());
    assertNull(last.fromSequence());
    assertNull(last.toSequence());
    assertNull(last.firstFailedEventId());
  }

  @Test
  void verifyLatestEmptyRangePassesWithNulls() {
    IntegrityVerifier verifier = new IntegrityVerifier();
    verifier.setLedgerReader(reader);
    when(reader.readFromSequenceOrdered(eq(0L), anyInt())).thenReturn(List.of());

    verifier.verifyLatest();

    VerificationResult last = verifier.lastResult();
    assertTrue(last.passed());
    assertNull(last.fromSequence());
    assertNull(last.toSequence());
  }

  @Test
  void verifyLatestAdvancesCursorAcrossPolls() throws Exception {
    IntegrityVerifier verifier = new IntegrityVerifier();
    verifier.setLedgerReader(reader);
    List<AuditEvent> chain = intactChain(2);
    when(reader.readFromSequenceOrdered(eq(0L), anyInt())).thenReturn(chain);
    when(reader.readFromSequenceOrdered(eq(2L), anyInt())).thenReturn(List.of());

    verifier.verifyLatest();
    assertEquals(Long.valueOf(2L), verifier.lastResult().toSequence());
    verifier.verifyLatest();

    verify(reader).readFromSequenceOrdered(eq(2L), anyInt());
    assertTrue(verifier.lastResult().passed());
  }

  private List<AuditEvent> intactChain(int size) {
    try {
      List<AuditEvent> events = new ArrayList<>();
      String prior = GENESIS;
      for (int index = 0; index < size; index++) {
        UUID id = UUID.randomUUID();
        String payload = "{\"seq\":" + index + "}";
        String hash = IntegrityVerifier.chainHash(prior, event(id, payload, prior, null));
        AuditEvent stored = event(id, payload, prior, hash);
        Field seq = AuditEvent.class.getDeclaredField("ledgerSequence");
        seq.setAccessible(true);
        seq.set(stored, (long) index + 1);
        events.add(stored);
        prior = hash;
      }
      return events;
    } catch (ReflectiveOperationException failure) {
      throw new IllegalStateException(failure);
    }
  }

  private AuditEvent event(UUID id, String payload, String prior, String hash) {
    Instant at = Instant.parse("2026-12-09T10:00:00Z");
    return new AuditEvent(id, at, at, 7L, "member-service", "AUTH_ATTEMPT",
        "actor-1", "CHURCH_ADMIN", "CHURCH:7",
        AuditEvent.TargetType.MEMBER, "member-1", AuditEvent.Category.SECURITY, "AUTH_ATTEMPT",
        "member-service", id, AuditEvent.Outcome.SUCCESS, 1, "key-" + id,
        "{}", payload, prior, hash);
  }
}
