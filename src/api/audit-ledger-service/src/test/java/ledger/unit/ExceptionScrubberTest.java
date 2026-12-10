package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.validation.ConstraintViolationException;
import java.util.Set;
import ledger.config.ErrorHandler;
import ledger.config.ExceptionScrubber;
import ledger.config.ExceptionScrubber.ScrubbedFailure;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

// Unit test for exception scrubbing (021-audit-log-ledger).
// It proves every failure maps to its fixed code, raw text redacts
// secrets, identifiers sanitise, and log lines hold zero secrets.
class ExceptionScrubberTest {

  private static final String SECRET = "hunter2-secret";

  @Test
  void validationFailedMapsCode() {
    assertEquals("VALIDATION_FAILED",
        ExceptionScrubber.codeFor(new ErrorHandler.ValidationFailedException("actor")));
  }

  @Test
  void beanValidationMapsCode() throws Exception {
    assertEquals("VALIDATION_FAILED", ExceptionScrubber.codeFor(beanValidationFailure()));
  }

  @Test
  void constraintViolationMapsCode() {
    assertEquals("VALIDATION_FAILED",
        ExceptionScrubber.codeFor(new ConstraintViolationException("bad", Set.of())));
  }

  @Test
  void unreadableBodyMapsCode() {
    assertEquals("VALIDATION_FAILED",
        ExceptionScrubber.codeFor(new HttpMessageNotReadableException("unreadable", null)));
  }

  @Test
  void identityAndAuthMapCodes() {
    assertEquals("NO_IDENTITY", ExceptionScrubber.codeFor(new ErrorHandler.NoIdentityException()));
    assertEquals("FORBIDDEN", ExceptionScrubber.codeFor(new ErrorHandler.ForbiddenException()));
    assertEquals("SCOPE_DENIED", ExceptionScrubber.codeFor(new ErrorHandler.ScopeDeniedException()));
  }

  @Test
  void conflictAndRateMapCodes() {
    assertEquals("KEY_CONFLICT", ExceptionScrubber.codeFor(new ErrorHandler.KeyConflictException()));
    assertEquals("EVENT_ID_CONFLICT",
        ExceptionScrubber.codeFor(new ErrorHandler.EventIdConflictException()));
    assertEquals("RATE_EXCEEDED", ExceptionScrubber.codeFor(new ErrorHandler.RateExceededException()));
  }

  @Test
  void nullAndUnknownMapRetryable() {
    assertEquals("RETRYABLE_FAULT", ExceptionScrubber.codeFor(null));
    assertEquals("RETRYABLE_FAULT",
        ExceptionScrubber.codeFor(new ErrorHandler.RetryableFaultException()));
    assertEquals("RETRYABLE_FAULT",
        ExceptionScrubber.codeFor(new RuntimeException("boom " + SECRET)));
  }

  @Test
  void scrubStringNullReturnsMarker() {
    assertEquals(ExceptionScrubber.REDACTED, ExceptionScrubber.scrub((String) null));
  }

  @Test
  void scrubStringRedactsSecretValues() {
    String scrubbed = ExceptionScrubber.scrub("password=" + SECRET);

    assertTrue(scrubbed.contains(ExceptionScrubber.REDACTED));
    assertFalse(scrubbed.contains(SECRET));
  }

  @Test
  void scrubStringRedactsTokenVariants() {
    String scrubbed = ExceptionScrubber.scrub("token=abc123 refresh_token=def456");

    assertTrue(scrubbed.contains(ExceptionScrubber.REDACTED));
    assertFalse(scrubbed.contains("abc123"));
    assertFalse(scrubbed.contains("def456"));
  }

  @Test
  void scrubStringIsCaseInsensitive() {
    String scrubbed = ExceptionScrubber.scrub("PASSWORD=" + SECRET);

    assertTrue(scrubbed.contains(ExceptionScrubber.REDACTED));
    assertFalse(scrubbed.contains(SECRET));
  }

  @Test
  void scrubColonAndJsonAndBareFormsRemoveSecrets() {
    String colon = ExceptionScrubber.scrub("password: " + SECRET);
    assertTrue(colon.contains(ExceptionScrubber.REDACTED));
    assertFalse(colon.contains(SECRET));

    String json = ExceptionScrubber.scrub("{\"password\": \"" + SECRET + "\"}");
    assertTrue(json.contains(ExceptionScrubber.REDACTED));
    assertFalse(json.contains(SECRET));

    String bare = ExceptionScrubber.scrub("user secret " + SECRET);
    assertTrue(bare.contains(ExceptionScrubber.REDACTED));
    assertFalse(bare.contains(SECRET));
  }

  @Test
  void scrubStringKeepsCodeWords() {
    String raw = "code=VALIDATION_FAILED field=actor";

    assertEquals(raw, ExceptionScrubber.scrub(raw));
  }

  @Test
  void fieldForExtractsAndSanitises() throws Exception {
    assertEquals("actor",
        ExceptionScrubber.fieldFor(new ErrorHandler.ValidationFailedException("actor")));
    assertEquals("unknown",
        ExceptionScrubber.fieldFor(new ErrorHandler.ValidationFailedException("evil; DROP x")));
    assertEquals("actor", ExceptionScrubber.fieldFor(beanValidationFailure()));
    assertEquals("body",
        ExceptionScrubber.fieldFor(new HttpMessageNotReadableException("unreadable", null)));
    assertEquals("unknown", ExceptionScrubber.fieldFor(null));
    assertEquals("unknown",
        ExceptionScrubber.fieldFor(new RuntimeException("boom")));
  }

  @Test
  void safeFieldNameRules() {
    assertEquals("actor.church-1", ExceptionScrubber.safeFieldName("actor.church-1"));
    assertEquals("actor", ExceptionScrubber.safeFieldName("  actor  "));
    assertEquals("unknown", ExceptionScrubber.safeFieldName(null));
    assertEquals("unknown", ExceptionScrubber.safeFieldName("   "));
    assertEquals("unknown", ExceptionScrubber.safeFieldName("has space"));
    assertEquals("unknown", ExceptionScrubber.safeFieldName("evil;password=x"));
    assertEquals("unknown", ExceptionScrubber.safeFieldName("a".repeat(65)));
  }

  @Test
  void safeCorrelationIdRules() {
    assertEquals("corr-1", ExceptionScrubber.safeCorrelationId("corr-1"));
    assertEquals("corr-1", ExceptionScrubber.safeCorrelationId("  corr-1  "));
    assertEquals("unknown", ExceptionScrubber.safeCorrelationId(null));
    assertEquals("unknown", ExceptionScrubber.safeCorrelationId("   "));
    assertEquals("unknown", ExceptionScrubber.safeCorrelationId("bad corr id!"));
    assertEquals("unknown", ExceptionScrubber.safeCorrelationId("has.dot"));
    assertEquals("unknown", ExceptionScrubber.safeCorrelationId("a".repeat(65)));
  }

  @Test
  void scrubbedFailureHoldsCodeFieldCorrelation() {
    ScrubbedFailure scrubbed =
        ExceptionScrubber.scrub(new ErrorHandler.KeyConflictException(), "corr-1");

    assertEquals("KEY_CONFLICT", scrubbed.code());
    assertEquals("unknown", scrubbed.field());
    assertEquals("corr-1", scrubbed.correlationId());
  }

  @Test
  void scrubNullFailureMapsRetryableWithUnknownCorrelation() {
    ScrubbedFailure scrubbed = ExceptionScrubber.scrub(null, null);

    assertEquals("RETRYABLE_FAULT", scrubbed.code());
    assertEquals("unknown", scrubbed.field());
    assertEquals("unknown", scrubbed.correlationId());
  }

  @Test
  void logWarnEmitsOnlyCodeCorrelationField() {
    ch.qos.logback.classic.Logger logger =
        (ch.qos.logback.classic.Logger) LoggerFactory.getLogger("scrub-test");
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);

    try {
      ExceptionScrubber.logWarn(logger, new RuntimeException("password=" + SECRET), "corr-1");

      assertEquals(1, appender.list.size());
      String line = appender.list.get(0).getFormattedMessage();
      assertTrue(line.contains("RETRYABLE_FAULT"));
      assertTrue(line.contains("corr-1"));
      assertTrue(line.contains("unknown"));
      assertFalse(line.contains(SECRET));
    } finally {
      logger.detachAppender(appender);
    }
  }

  @Test
  void logWarnSanitisesHostileCorrelation() {
    ch.qos.logback.classic.Logger logger =
        (ch.qos.logback.classic.Logger) LoggerFactory.getLogger("scrub-test");
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);

    try {
      ExceptionScrubber.logWarn(logger, new RuntimeException("boom"), "bad corr " + SECRET);

      assertEquals(1, appender.list.size());
      String line = appender.list.get(0).getFormattedMessage();
      assertTrue(line.contains("unknown"));
      assertFalse(line.contains(SECRET));
    } finally {
      logger.detachAppender(appender);
    }
  }

  @Test
  void logWarnNullLoggerIgnored() {
    Logger nullLogger = null;

    assertDoesNotThrow(
        () -> ExceptionScrubber.logWarn(nullLogger, new RuntimeException("boom"), "corr-1"));
  }

  private static MethodArgumentNotValidException beanValidationFailure() throws Exception {
    MethodParameter parameter =
        new MethodParameter(String.class.getMethod("toString"), -1);
    BeanPropertyBindingResult binding =
        new BeanPropertyBindingResult(new Object(), "target");
    binding.addError(new FieldError("target", "actor", "rejected"));
    return new MethodArgumentNotValidException(parameter, binding);
  }
}
