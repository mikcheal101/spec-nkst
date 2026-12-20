package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import contrib.config.ErrorHandler;
import contrib.config.VirtualAccountUnavailableException;
import contrib.config.VirtualAccountUnavailableHandler;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

// The 409 body always carries a resolved correlation id: the sanitised
// header, then MDC, then a minted UUID. It never falls back to the literal
// "unknown" and never echoes an unsafe header.
class VirtualAccountUnavailableHandlerTest {

  private final VirtualAccountUnavailableHandler handler = new VirtualAccountUnavailableHandler();

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  private ErrorHandler.ErrorResponse handle(String correlationHeader) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    if (correlationHeader != null) {
      request.addHeader("X-Correlation-Id", correlationHeader);
    }
    ResponseEntity<ErrorHandler.ErrorResponse> response =
        handler.handle(new VirtualAccountUnavailableException(), request);
    assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
    assertNotNull(response.getBody());
    assertEquals(VirtualAccountUnavailableHandler.CODE, response.getBody().code());
    return response.getBody();
  }

  @Test
  void conflictKeepsValidCorrelationHeader() {
    assertEquals("corr-123", handle("corr-123").correlationId());
  }

  @Test
  void conflictMintsCorrelationWhenHeaderAbsent() {
    String correlation = handle(null).correlationId();
    assertNotEquals("unknown", correlation);
    assertUuid(correlation);
  }

  @Test
  void conflictMintsCorrelationWhenHeaderInvalid() {
    String correlation = handle("bad header!").correlationId();
    assertNotEquals("unknown", correlation);
    assertNotEquals("bad header!", correlation);
    assertUuid(correlation);
  }

  @Test
  void conflictFallsBackToMdcWhenHeaderAbsent() {
    MDC.put("correlationId", "mdc-1");
    assertEquals("mdc-1", handle(null).correlationId());
  }

  @Test
  void conflictFallsBackToMdcWhenHeaderInvalid() {
    MDC.put("correlationId", "mdc-2");
    assertEquals("mdc-2", handle("bad header!").correlationId());
  }

  private static void assertUuid(String correlationId) {
    assertNotNull(correlationId);
    UUID.fromString(correlationId);
  }
}
