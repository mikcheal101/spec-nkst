package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.config.ErrorHandler;
import contrib.controller.CallerBinding;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

// One correlation id per request: the id used by gateway/audit/outbox logs
// must equal the id in the error body, whatever the inbound header holds.
class CorrelationConsistencyTest {

  private static final String HEADER = "X-Correlation-Id";
  private static final String UUID_PATTERN =
      "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  private final ErrorHandler handler = new ErrorHandler();

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  private String internalId(MockHttpServletRequest request) {
    return CallerBinding.correlationOf(request);
  }

  private String wireId(MockHttpServletRequest request) {
    ResponseEntity<ErrorHandler.ErrorResponse> response = handler.handleNoIdentity(
        new ErrorHandler.NoIdentityException(), request);
    assertNotNull(response.getBody());
    return response.getBody().correlationId();
  }

  @Test
  void absentHeader_mintsOneSharedId() {
    MockHttpServletRequest request = new MockHttpServletRequest();

    String internal = internalId(request);
    String wire = wireId(request);

    assertEquals(internal, wire);
    assertTrue(wire.matches(UUID_PATTERN));
  }

  @Test
  void invalidHeader_mintsOneSharedId() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(HEADER, "bad header!");

    String internal = internalId(request);
    String wire = wireId(request);

    assertEquals(internal, wire);
    assertTrue(wire.matches(UUID_PATTERN));
  }

  @Test
  void validHeader_isSharedAndSanitized() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(HEADER, "  corr-123  ");

    assertEquals("corr-123", internalId(request));
    assertEquals("corr-123", wireId(request));
  }

  @Test
  void errorFirst_thenInternalLogReusesTheSameId() {
    MockHttpServletRequest request = new MockHttpServletRequest();

    String wire = wireId(request);
    String internal = internalId(request);

    assertEquals(wire, internal);
  }

  @Test
  void hostileHeader_isScrubbedOnceAndNeverEchoed() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(HEADER, "evil; DROP TABLE contributions -- hunter2");

    String internal = internalId(request);
    String wire = wireId(request);

    assertEquals(internal, wire);
    assertFalse(wire.contains("DROP"));
    assertFalse(wire.contains(" "));
    assertFalse(wire.contains(";"));
    assertTrue(wire.matches(UUID_PATTERN));
  }

  @Test
  void mdcFallback_isSharedWhenHeaderIsAbsent() {
    MDC.put("correlationId", "mdc-1");
    MockHttpServletRequest request = new MockHttpServletRequest();

    assertEquals("mdc-1", internalId(request));
    assertEquals("mdc-1", wireId(request));
  }

  @Test
  void repeatedResolutionsStayStable() {
    MockHttpServletRequest request = new MockHttpServletRequest();

    String first = internalId(request);
    String second = internalId(request);
    String wire = wireId(request);

    assertEquals(first, second);
    assertEquals(first, wire);
    UUID.fromString(wire);
  }

  @Test
  void unsafeBoundAttribute_isNeverEchoed() {
    MockHttpServletRequest request = new MockHttpServletRequest() {
      @Override
      public Object getAttribute(String name) {
        return "bad header!";
      }
    };

    String id = internalId(request);

    assertFalse(id.contains(" "));
    assertTrue(id.matches(UUID_PATTERN));
  }
}
