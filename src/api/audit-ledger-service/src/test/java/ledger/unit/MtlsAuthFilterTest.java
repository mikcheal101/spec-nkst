package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.FilterChain;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import ledger.security.MtlsAuthFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

// Unit tests for MtlsAuthFilter (feature 021-audit-log-ledger, FR-030).
// Plain JUnit 5 with Spring mock web objects; no container, no Docker.
class MtlsAuthFilterTest {

  @BeforeEach
  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  private MtlsAuthFilter openFilter() {
    return new MtlsAuthFilter(Set.of(""), Set.of(""), 90);
  }

  private MockHttpServletRequest verifiedRequest(String uri, String cn) {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
    request.addHeader("X-Ssl-Client-Verified", "SUCCESS");
    if (cn != null) {
      request.addHeader("X-Ssl-Client-CN", cn);
    }
    return request;
  }

  private FilterChain trackingChain(AtomicBoolean called) {
    return (req, res) -> called.set(true);
  }

  @Test
  void healthAndInfoPathsBypassFilter() throws Exception {
    MtlsAuthFilter filter = openFilter();
    for (String uri : new String[] {"/actuator/health", "/actuator/health/liveness", "/actuator/info"}) {
      MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
      MockHttpServletResponse response = new MockHttpServletResponse();
      AtomicBoolean called = new AtomicBoolean();
      filter.doFilter(request, response, trackingChain(called));
      assertTrue(called.get(), "expected bypass for " + uri);
      assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
  }

  @Test
  void missingIdentityDeniesWithNoIdentity() throws Exception {
    MtlsAuthFilter filter = openFilter();
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    filter.doFilter(request, response, trackingChain(called));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(!called.get());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }

  @Test
  void revokedIdentityDeniesWithRevokedIdentity() throws Exception {
    MtlsAuthFilter filter = new MtlsAuthFilter(Set.of(""), Set.of("ledger-writer"), 90);
    MockHttpServletRequest request = verifiedRequest("/api/v1/entries", "ledger-writer");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    filter.doFilter(request, response, trackingChain(called));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("REVOKED_IDENTITY"));
    assertTrue(!called.get());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }

  @Test
  void validCnHeaderMapsServiceAndSetsAuthentication() throws Exception {
    MtlsAuthFilter filter = openFilter();
    MockHttpServletRequest request = verifiedRequest("/api/v1/entries", "ledger-writer");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    filter.doFilter(request, response, trackingChain(called));
    assertTrue(called.get());
    var auth = SecurityContextHolder.getContext().getAuthentication();
    assertTrue(auth != null && auth.isAuthenticated());
    assertEquals("ledger-writer", auth.getPrincipal());
    assertTrue(auth.getAuthorities().stream()
        .anyMatch(a -> "ROLE_SERVICE".equals(a.getAuthority())));
  }

  @Test
  void invalidCnDenied() throws Exception {
    MtlsAuthFilter filter = openFilter();
    MockHttpServletRequest request = verifiedRequest("/api/v1/entries", "not a service!!");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    filter.doFilter(request, response, trackingChain(called));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(!called.get());
  }

  @Test
  void allowlistBlocksUnlistedService() throws Exception {
    MtlsAuthFilter filter = new MtlsAuthFilter(Set.of("ledger-writer"), Set.of(""), 90);
    MockHttpServletRequest request = verifiedRequest("/api/v1/entries", "other-service");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    filter.doFilter(request, response, trackingChain(called));
    assertEquals(401, response.getStatus());
    assertTrue(!called.get());
  }

  @Test
  void allowlistPermitsListedService() throws Exception {
    MtlsAuthFilter filter = new MtlsAuthFilter(Set.of("ledger-writer"), Set.of(""), 90);
    MockHttpServletRequest request = verifiedRequest("/api/v1/entries", "ledger-writer");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    filter.doFilter(request, response, trackingChain(called));
    assertTrue(called.get());
    assertEquals("ledger-writer",
        SecurityContextHolder.getContext().getAuthentication().getPrincipal());
  }

  @Test
  void dnWithCnPrefixNormalizes() throws Exception {
    MtlsAuthFilter filter = openFilter();
    MockHttpServletRequest request =
        verifiedRequest("/api/v1/entries", "CN=Ledger-Writer, OU=Ledger");
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, (req, res) -> {});
    assertEquals("ledger-writer",
        SecurityContextHolder.getContext().getAuthentication().getPrincipal());
  }

  @Test
  void uppercaseCnLowercased() throws Exception {
    MtlsAuthFilter filter = openFilter();
    MockHttpServletRequest request = verifiedRequest("/api/v1/entries", "LEDGER-WRITER");
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, (req, res) -> {});
    assertEquals("ledger-writer",
        SecurityContextHolder.getContext().getAuthentication().getPrincipal());
  }

  @Test
  void invalidCharsRejected() throws Exception {
    MtlsAuthFilter filter = openFilter();
    for (String bad : new String[] {"bad_service!", "a", "", "UPPER UNDERSCORE_X"}) {
      SecurityContextHolder.clearContext();
      MockHttpServletRequest request = verifiedRequest("/api/v1/entries", bad);
      MockHttpServletResponse response = new MockHttpServletResponse();
      AtomicBoolean called = new AtomicBoolean();
      filter.doFilter(request, response, trackingChain(called));
      assertEquals(401, response.getStatus(), "expected deny for [" + bad + "]");
      assertTrue(!called.get());
    }
  }

  @Test
  void denyBodyEchoesCorrelationId() throws Exception {
    MtlsAuthFilter filter = openFilter();
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    request.addHeader("X-Correlation-Id", "corr-123");
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, (req, res) -> {});
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("corr-123"));
  }

  @Test
  void maxCertAgeDaysDefaultsToNinety() throws Exception {
    boolean hasDefault90 = false;
    for (var anns : MtlsAuthFilter.class.getDeclaredConstructors()[0].getParameterAnnotations()) {
      for (var ann : anns) {
        if (ann instanceof Value v && v.value().contains(":90}")) {
          hasDefault90 = true;
        }
      }
    }
    assertTrue(hasDefault90, "expected max-cert-age-days default of 90");
    Method accessor = MtlsAuthFilter.class.getDeclaredMethod("maxCertAgeDays");
    accessor.setAccessible(true);
    assertEquals(90, (int) accessor.invoke(openFilter()));
  }
}
