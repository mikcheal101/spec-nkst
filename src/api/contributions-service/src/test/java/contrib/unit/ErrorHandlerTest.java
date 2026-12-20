package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import jakarta.validation.ConstraintViolationException;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;

// Unit test for the contributions-service error handler. Every failure
// maps to its fixed status, code, and safe message; the correlation id is
// sanitised from the header, then MDC, then generated as a UUID.
class ErrorHandlerTest {

  private final ErrorHandler handler = new ErrorHandler();

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  private static MockHttpServletRequest requestWith(String correlationId) {
    MockHttpServletRequest req = new MockHttpServletRequest();
    if (correlationId != null) {
      req.addHeader("X-Correlation-Id", correlationId);
    }
    return req;
  }

  private static void assertBody(ResponseEntity<ErrorHandler.ErrorResponse> res,
      HttpStatus status, String code, String message, String correlationId) {
    assertEquals(status, res.getStatusCode());
    assertNotNull(res.getBody());
    assertEquals(code, res.getBody().code());
    assertEquals(message, res.getBody().message());
    assertEquals(correlationId, res.getBody().correlationId());
  }

  private static String probe(String value) {
    return value;
  }

  private static MethodArgumentNotValidException beanValidationFailure() throws Exception {
    MethodParameter param = new MethodParameter(
        ErrorHandlerTest.class.getDeclaredMethod("probe", String.class), 0);
    BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "req");
    binding.addError(new FieldError("req", "eventType", "must not be null"));
    return new MethodArgumentNotValidException(param, binding);
  }

  @Test
  void validationFailedMaps400() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleValidationFailed(
        new ErrorHandler.ValidationFailedException("eventType"), requestWith("c-1"));
    assertBody(res, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
        "Request validation failed.", "c-1");
  }

  @Test
  void currencyUnsupportedMaps422() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleCurrencyUnsupported(
        new CurrencyUnsupportedException("gbp"), requestWith("c-16"));
    assertBody(res, HttpStatus.UNPROCESSABLE_ENTITY, "CURRENCY_UNSUPPORTED",
        "Payment channel does not support the requested currency.", "c-16");
    assertEquals(null, new CurrencyUnsupportedException(null).currency());
  }

  @Test
  void beanValidationMaps400() throws Exception {
    ResponseEntity<ErrorHandler.ErrorResponse> res =
        handler.handleBeanValidation(beanValidationFailure(), requestWith("c-2"));
    assertBody(res, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
        "Request validation failed.", "c-2");
  }

  @Test
  void constraintViolationMaps400() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleConstraint(
        new ConstraintViolationException(Collections.emptySet()), requestWith("c-3"));
    assertBody(res, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
        "Request validation failed.", "c-3");
  }

  @Test
  void unreadableBodyMaps400() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleUnreadable(
        new HttpMessageNotReadableException("unreadable", null), requestWith("c-4"));
    assertBody(res, HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
        "Request validation failed.", "c-4");
  }

  @Test
  void noIdentityMaps401() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), requestWith("c-5"));
    assertBody(res, HttpStatus.UNAUTHORIZED, "NO_IDENTITY",
        "Caller identity is missing.", "c-5");
  }

  @Test
  void forbiddenMaps403() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleForbidden(
        new ErrorHandler.ForbiddenException(), requestWith("c-6"));
    assertBody(res, HttpStatus.FORBIDDEN, "FORBIDDEN", "Caller lacks permission.", "c-6");
  }

  @Test
  void scopeDeniedMaps403() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleScopeDenied(
        new ErrorHandler.ScopeDeniedException(), requestWith("c-7"));
    assertBody(res, HttpStatus.FORBIDDEN, "SCOPE_DENIED",
        "Caller scope does not grant access.", "c-7");
  }

  @Test
  void keyConflictMaps409() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleKeyConflict(
        new ErrorHandler.KeyConflictException(), requestWith("c-8"));
    assertBody(res, HttpStatus.CONFLICT, "KEY_CONFLICT",
        "Idempotency key already exists.", "c-8");
  }

  @Test
  void referenceConflictMaps409() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleReferenceConflict(
        new ErrorHandler.ReferenceConflictException(), requestWith("c-9"));
    assertBody(res, HttpStatus.CONFLICT, "REFERENCE_CONFLICT",
        "Idempotency key was already used with a different request payload.", "c-9");
  }

  @Test
  void rateExceededMaps429() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleRateExceeded(
        new ErrorHandler.RateExceededException(), requestWith("c-10"));
    assertBody(res, HttpStatus.TOO_MANY_REQUESTS, "RATE_EXCEEDED",
        "Request rate limit exceeded.", "c-10");
  }

  @Test
  void retryableMaps503() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleRetryable(
        new ErrorHandler.RetryableFaultException(), requestWith("c-11"));
    assertBody(res, HttpStatus.SERVICE_UNAVAILABLE, "RETRYABLE_FAULT",
        "Transient fault. Retry the request.", "c-11");
  }

  @Test
  void genericExceptionMaps500() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleUnknown(
        new IllegalStateException("boom"), requestWith("c-12"));
    assertBody(res, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_FAULT",
        "Internal fault occurred.", "c-12");
  }

  @Test
  void frameworkErrorKeepsCodedBodyAndCorrelation() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleUnknown(
        new HttpRequestMethodNotSupportedException("POST"), requestWith("c-13"));
    assertEquals(HttpStatus.METHOD_NOT_ALLOWED, res.getStatusCode());
    assertNotNull(res.getBody());
    assertEquals("METHOD_NOT_ALLOWED", res.getBody().code());
    assertEquals("Method not allowed.", res.getBody().message());
    assertEquals("c-13", res.getBody().correlationId());
  }

  @Test
  void frameworkErrorWithUnmappedStatusUsesDefaultMessage() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleUnknown(
        new ErrorResponseException(HttpStatus.NOT_FOUND), requestWith("c-14"));
    assertEquals(HttpStatus.NOT_FOUND, res.getStatusCode());
    assertNotNull(res.getBody());
    assertEquals("NOT_FOUND", res.getBody().code());
    assertEquals("Transient fault. Retry the request.", res.getBody().message());
    assertEquals("c-14", res.getBody().correlationId());
  }

  @Test
  void frameworkErrorWithUnknownStatusCodeFallsBackToInternalCode() {
    HttpStatusCode odd = HttpStatusCode.valueOf(599);
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleUnknown(
        new ErrorResponseException(odd), requestWith("c-15"));
    assertEquals(599, res.getStatusCode().value());
    assertNotNull(res.getBody());
    assertEquals("INTERNAL_SERVER_ERROR", res.getBody().code());
    assertEquals("Transient fault. Retry the request.", res.getBody().message());
    assertEquals("c-15", res.getBody().correlationId());
  }

  @Test
  void correlationHeaderPreferredOverMdc() {
    MDC.put("correlationId", "mdc-1");
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), requestWith("header-1"));
    assertEquals("header-1", res.getBody().correlationId());
  }

  @Test
  void correlationFallsBackToMdc() {
    MDC.put("correlationId", "mdc-2");
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), requestWith(null));
    assertEquals("mdc-2", res.getBody().correlationId());
  }

  @Test
  void invalidHeaderFallsBackToMdc() {
    MDC.put("correlationId", "mdc-3");
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), requestWith("bad header!"));
    assertEquals("mdc-3", res.getBody().correlationId());
  }

  @Test
  void blankHeaderFallsBackToMdc() {
    MDC.put("correlationId", "mdc-4");
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), requestWith("   "));
    assertEquals("mdc-4", res.getBody().correlationId());
  }

  @Test
  void blankMdcGeneratesUuid() {
    MDC.put("correlationId", "   ");
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), requestWith(null));
    assertUuid(res.getBody().correlationId());
  }

  @Test
  void invalidMdcGeneratesUuid() {
    MDC.put("correlationId", "bad mdc!");
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), requestWith(null));
    assertUuid(res.getBody().correlationId());
  }

  @Test
  void nullRequestGeneratesUuid() {
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), null);
    assertUuid(res.getBody().correlationId());
  }

  @Test
  void hostileCorrelationHeaderIsSanitized() {
    String nasty = "evil; DROP TABLE contributions -- hunter2 <script>alert(1)</script>";
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), requestWith(nasty));
    assertNotNull(res.getBody());
    String correlation = res.getBody().correlationId();
    assertNotNull(correlation);
    assertNotEquals(nasty, correlation);
    assertFalse(correlation.contains("DROP"));
    assertFalse(correlation.contains(" "));
    assertFalse(correlation.contains(";"));
    assertFalse(correlation.contains("<"));
  }

  @Test
  void bodiesContainZeroSecrets() {
    String secretMessage = "boom secret hunter2 password=x token=abc Bearer xyz api-key=1";
    ResponseEntity<ErrorHandler.ErrorResponse> res = handler.handleUnknown(
        new IllegalStateException(secretMessage), requestWith("c-99"));
    assertNotNull(res.getBody());
    String combined = (res.getBody().code() + " " + res.getBody().message()
        + " " + res.getBody().correlationId()).toLowerCase();
    for (String leak : new String[] {"hunter2", "password", "token", "bearer", "api-key",
        "authorization", "secret"}) {
      assertFalse(combined.contains(leak), "leaked: " + leak);
    }
    assertEquals("Internal fault occurred.", res.getBody().message());
  }

  private static void assertUuid(String correlationId) {
    assertNotNull(correlationId);
    assertFalse(correlationId.isBlank());
    UUID.fromString(correlationId);
  }
}
