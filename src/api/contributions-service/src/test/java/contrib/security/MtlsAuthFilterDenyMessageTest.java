package contrib.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;

// The Error schema requires a non-null message, so an unmapped deny code must
// still serialize one. Both production call sites use mapped literals today;
// this pins the fallback so a future code cannot emit "message":null.
class MtlsAuthFilterDenyMessageTest {

  @Test
  void unmappedDenyCode_serializesFallbackMessage() throws Exception {
    MtlsAuthFilter filter = new MtlsAuthFilter(Set.of(), Set.of(), 90, false);
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.deny(response, "corr-1", "UNMAPPED_CODE");

    var body = new ObjectMapper().readTree(response.getContentAsString());
    assertEquals("UNMAPPED_CODE", body.get("code").asString());
    assertEquals("Request denied.", body.get("message").asString());
    assertEquals("corr-1", body.get("correlationId").asString());
  }
}
