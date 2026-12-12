package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import contrib.config.ErrorHandler;
import contrib.config.ExceptionScrubber;
import contrib.config.ExceptionScrubber.ScrubbedFailure;
import jakarta.validation.ConstraintViolationException;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

// Unit test for exception scrubbing in the contributions service.
// It proves every failure maps to its fixed code, raw text redacts
// secrets, identifiers sanitise, and log lines hold zero secrets.
class ExceptionScrubberTest {

  private static final String SECRET = "hunter2-secret";

  @Test
  void codeForMapsValidationFamily() throws Exception {
    assertEquals("VALIDATION_FAILED",
        ExceptionScrubber.codeFor(new ErrorHandler.ValidationFailedException("actor")));
    assertEquals("VALIDATION_FAILED", ExceptionScrubber.codeFor(beanValidationFailure()));
    assertEquals("VALIDATION_FAILED",
        ExceptionScrubber.codeFor(new ConstraintViolationException("bad", Set.of())));
    assertEquals("VALIDATION_FAILED",
        ExceptionScrubber.codeFor(new HttpMessageNotReadableException("unreadable", null)));
  }

  @Test
  void codeForMapsIdentityAndAuthFamily() {
    assertEquals("NO_IDENTITY", ExceptionScrubber.codeFor(new ErrorHandler.NoIdentityException()));
    assertEquals("FORBIDDEN", ExceptionScrubber.codeFor(new ErrorHandler.ForbiddenException()));
    assertEquals("SCOPE_DENIED",
        ExceptionScrubber.codeFor(new ErrorHandler.ScopeDeniedException()));
  }

  @Test
  void codeForMapsConflictAndRateFamily() {
    assertEquals("KEY_CONFLICT", ExceptionScrubber.codeFor(new ErrorHandler.KeyConflictException()));
    assertEquals("REFERENCE_CONFLICT",
        ExceptionScrubber.codeFor(new ErrorHandler.ReferenceConflictException()));
    assertEquals("RATE_EXCEEDED",
        ExceptionScrubber.codeFor(new ErrorHandler.RateExceededException()));
  }

  @Test
  void codeForFallsBackToRetryable() {
    assertEquals("RETRYABLE_FAULT",
        ExceptionScrubber.codeFor(new ErrorHandler.RetryableFaultException()));
    assertEquals("RETRYABLE_FAULT", ExceptionScrubber.codeFor(new RuntimeException("boom")));
    assertEquals("RETRYABLE_FAULT", ExceptionScrubber.codeFor(null));
  }

  @Test
  void fieldForExtractsAndSanitises() throws Exception {
    assertEquals("actor",
        ExceptionScrubber.fieldFor(new ErrorHandler.ValidationFailedException("actor")));
    assertEquals("unknown",
        ExceptionScrubber.fieldFor(new ErrorHandler.ValidationFailedException("evil; DROP x")));
    assertEquals("unknown",
        ExceptionScrubber.fieldFor(new ErrorHandler.ValidationFailedException(null)));
    assertEquals("eventType", ExceptionScrubber.fieldFor(beanValidationFailure()));
    assertEquals("unknown", ExceptionScrubber.fieldFor(beanValidationWithoutFields()));
    assertEquals("body",
        ExceptionScrubber.fieldFor(new HttpMessageNotReadableException("unreadable", null)));
    assertEquals("unknown", ExceptionScrubber.fieldFor(new RuntimeException("boom")));
    assertEquals("unknown", ExceptionScrubber.fieldFor(null));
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
  void isSensitiveNameDetectsCredentialFragments() {
    assertFalse(ExceptionScrubber.isSensitiveName(null));
    assertFalse(ExceptionScrubber.isSensitiveName("   "));
    assertFalse(ExceptionScrubber.isSensitiveName("amount"));
    assertFalse(ExceptionScrubber.isSensitiveName("churchId"));

    assertTrue(ExceptionScrubber.isSensitiveName("password"));
    assertTrue(ExceptionScrubber.isSensitiveName("X-Api-Key"));
    assertTrue(ExceptionScrubber.isSensitiveName("client_secret"));
    assertTrue(ExceptionScrubber.isSensitiveName("Authorization"));
    assertTrue(ExceptionScrubber.isSensitiveName("refreshToken"));
    assertTrue(ExceptionScrubber.isSensitiveName("credential"));
    assertTrue(ExceptionScrubber.isSensitiveName("session-token"));
  }

  @Test
  void scrubStringNullReturnsMarker() {
    assertEquals(ExceptionScrubber.REDACTED, ExceptionScrubber.scrub((String) null));
  }

  @Test
  void scrubStringKeepsCleanText() {
    String raw = "code=VALIDATION_FAILED field=actor";
    assertEquals(raw, ExceptionScrubber.scrub(raw));
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "password=" + SECRET,
      "password: " + SECRET,
      "PASSWORD = " + SECRET,
      "\"password\": \"" + SECRET + "\"",
      "client_secret=" + SECRET,
      "api-key=" + SECRET,
      "access_key=" + SECRET,
      "refresh_token=" + SECRET,
      "session-token=" + SECRET,
      "id_token=" + SECRET,
      "authorization=" + SECRET,
      "bearer=" + SECRET,
      "credential=" + SECRET,
      "private_key=" + SECRET
  })
  void namedSecretFormsRedacted(String raw) {
    String scrubbed = ExceptionScrubber.scrub(raw);

    assertTrue(scrubbed.contains(ExceptionScrubber.REDACTED));
    assertFalse(scrubbed.contains(SECRET));
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "user secret " + SECRET,
      "token abc123",
      "password hunter2"
  })
  void bareSecretFormsRedacted(String raw) {
    String scrubbed = ExceptionScrubber.scrub(raw);

    assertTrue(scrubbed.contains(ExceptionScrubber.REDACTED));
    assertFalse(scrubbed.contains("hunter2"));
    assertFalse(scrubbed.contains("abc123"));
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "-----BEGIN RSA PRIVATE KEY-----",
      "AKIAIOSFODNN7EXAMPLE",
      "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.c2ln",
      "Bearer abc123",
      "sk_live_abc123",
      "sk_test_abc123",
      "ghp_abc123",
      "gho_abc123",
      "xoxb-123-abc",
      "xoxp-123-abc",
      "xoxa-123-abc"
  })
  void secretValueShapesRedacted(String secret) {
    String scrubbed = ExceptionScrubber.scrub("leak " + secret + " end");

    assertTrue(scrubbed.contains(ExceptionScrubber.REDACTED));
    assertFalse(scrubbed.contains(secret));
  }

  @Test
  void scrubbedFailureHoldsOnlyCodeFieldCorrelation() {
    ScrubbedFailure scrubbed =
        ExceptionScrubber.scrub(new ErrorHandler.ValidationFailedException("actor"), "corr-1");

    assertEquals("VALIDATION_FAILED", scrubbed.code());
    assertEquals("actor", scrubbed.field());
    assertEquals("corr-1", scrubbed.correlationId());
  }

  @Test
  void scrubNullFailureMapsRetryableWithUnknownCorrelation() {
    ScrubbedFailure scrubbed = ExceptionScrubber.scrub((Throwable) null, null);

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

  private static String probe(String value) {
    return value;
  }

  private static MethodArgumentNotValidException beanValidationFailure() throws Exception {
    MethodParameter parameter = new MethodParameter(
        ExceptionScrubberTest.class.getDeclaredMethod("probe", String.class), 0);
    BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "req");
    binding.addError(new FieldError("req", "eventType", "must not be null"));
    return new MethodArgumentNotValidException(parameter, binding);
  }

  private static MethodArgumentNotValidException beanValidationWithoutFields() throws Exception {
    MethodParameter parameter = new MethodParameter(
        ExceptionScrubberTest.class.getDeclaredMethod("probe", String.class), 0);
    return new MethodArgumentNotValidException(parameter,
        new BeanPropertyBindingResult(new Object(), "req"));
  }
}
