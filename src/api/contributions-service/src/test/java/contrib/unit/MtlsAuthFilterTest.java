package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import contrib.security.MtlsAuthFilter;
import jakarta.servlet.FilterChain;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

// US1 producer identity, header paths: mTLS filter unit checks. No Spring
// context, no I/O. Missing, malformed or revoked identities deny with 401
// and a scrubbed correlation id; only a verified identity on a populated
// allow-list reaches the chain with ROLE_SERVICE. Certificate-chain paths
// live in MtlsAuthFilterChainTest.
class MtlsAuthFilterTest {

  private static final String CN_HEADER = "X-Ssl-Client-CN";
  private static final String VERIFIED_HEADER = "X-Ssl-Client-Verified";
  private static final String CORR_HEADER = "X-Correlation-Id";
  private static final String UUID_PATTERN =
      "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  static MtlsAuthFilter filter(Set<String> allowed, Set<String> revoked, boolean trust) {
    return new MtlsAuthFilter(allowed, revoked, 90, trust);
  }

  static MockHttpServletRequest request(String path) {
    return new MockHttpServletRequest("GET", path);
  }

  static MockHttpServletResponse response() {
    return new MockHttpServletResponse();
  }

  static MockHttpServletRequest identified(String cn) {
    MockHttpServletRequest request = request("/contributions");
    request.addHeader(VERIFIED_HEADER, "SUCCESS");
    request.addHeader(CN_HEADER, cn);
    return request;
  }

  static void assertDenied(MockHttpServletResponse response, String code) throws Exception {
    assertEquals(401, response.getStatus());
    assertEquals("application/json", response.getContentType());
    assertTrue(response.getContentAsString().contains("\"code\":\"" + code + "\""),
        response.getContentAsString());
  }

  @Test
  void actuatorHealthAndInfo_skipFilter() throws Exception {
    MtlsAuthFilter filter = filter(Set.of(), Set.of(), false);
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletResponse response = response();

    filter.doFilter(request("/actuator/health/liveness"), response, chain);
    filter.doFilter(request("/actuator/info"), response, chain);

    verify(chain, times(2)).doFilter(any(), any());
    assertEquals(200, response.getStatus());
  }

  @Test
  void missingIdentity_deniesWithGeneratedCorrelationId() throws Exception {
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of(), true)
        .doFilter(request("/contributions"), response, chain);

    verifyNoInteractions(chain);
    assertDenied(response, "NO_IDENTITY");
    assertTrue(response.getContentAsString().matches("(?s).*" + UUID_PATTERN + ".*"),
        response.getContentAsString());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }

  @Test
  void verifiedHeader_authenticatesNormalizedService() throws Exception {
    MockHttpServletRequest request = identified("CN=Payments-Service, OU=prod");
    FilterChain chain = mock(FilterChain.class);

    filter(Set.of("payments-service"), Set.of(), true).doFilter(request, response(), chain);

    verify(chain).doFilter(eq(request), any());
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    assertNotNull(auth);
    assertTrue(auth.isAuthenticated());
    assertEquals("payments-service", auth.getName());
    assertEquals("ROLE_SERVICE", auth.getAuthorities().iterator().next().getAuthority());
  }

  @Test
  void headerIdentityIgnoredWhenTrustHeadersOff() throws Exception {
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of(), false)
        .doFilter(identified("payments-service"), response, chain);

    verifyNoInteractions(chain);
    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void nullSetsAndNullEntries_denySafely() throws Exception {
    Set<String> sparse = new HashSet<>(Arrays.asList(null, " ", ""));
    MtlsAuthFilter sparseFilter = filter(sparse, sparse, true);
    MockHttpServletResponse denied = response();

    sparseFilter.doFilter(identified("payments-service"), denied, mock(FilterChain.class));

    assertDenied(denied, "NO_IDENTITY");
    FilterChain chain = mock(FilterChain.class);
    filter(new HashSet<>(Arrays.asList(null, "payments-service")),
        null, true).doFilter(identified("payments-service"), response(), chain);
    verify(chain).doFilter(any(), any());
  }

  @Test
  void emptyAllowList_alwaysDenies() throws Exception {
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletResponse response = response();

    filter(Set.of(), Set.of(), true).doFilter(identified("payments-service"), response, chain);

    verifyNoInteractions(chain);
    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void blankOnlyAllowList_denies() throws Exception {
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletResponse response = response();

    filter(Set.of(" ", ""), Set.of(), true)
        .doFilter(identified("payments-service"), response, chain);

    verifyNoInteractions(chain);
    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void unverifiedHeader_denies() throws Exception {
    MockHttpServletRequest request = request("/contributions");
    request.addHeader(VERIFIED_HEADER, "FAILED");
    request.addHeader(CN_HEADER, "payments-service");
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of(), true).doFilter(request, response, chain);

    verifyNoInteractions(chain);
    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void verifiedHeaderWithoutCn_denies() throws Exception {
    MockHttpServletRequest request = request("/contributions");
    request.addHeader(VERIFIED_HEADER, "SUCCESS");
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of(), true).doFilter(request, response, chain);

    verifyNoInteractions(chain);
    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void blankCn_denies() throws Exception {
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of(), true)
        .doFilter(identified("   "), response, mock(FilterChain.class));

    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void malformedCn_denies() throws Exception {
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of(), true).doFilter(identified("payments_service"),
        response, mock(FilterChain.class));

    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void allowList_acceptsListedAndRejectsOthers() throws Exception {
    MtlsAuthFilter filter = filter(Set.of("payments-service"), Set.of(), true);
    FilterChain chain = mock(FilterChain.class);

    filter.doFilter(identified("payments-service"), response(), chain);
    verify(chain).doFilter(any(), any());
    SecurityContextHolder.clearContext();

    MockHttpServletResponse denied = response();
    filter.doFilter(identified("reporting-service"), denied, chain);
    assertDenied(denied, "NO_IDENTITY");
  }

  @Test
  void revokedService_deniesAndEchoesTrimmedCorrelationId() throws Exception {
    MockHttpServletRequest request = identified("payments-service");
    request.addHeader(CORR_HEADER, "  corr-123  ");
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of("payments-service"), true)
        .doFilter(request, response, chain);

    verifyNoInteractions(chain);
    assertDenied(response, "REVOKED_IDENTITY");
    assertTrue(response.getContentAsString().contains(
        "\"message\":\"Caller identity is revoked.\""), response.getContentAsString());
    assertTrue(response.getContentAsString().contains("\"correlationId\":\"corr-123\""));
  }

  @Test
  void blankCorrelationHeader_fallsBackToGeneratedId() throws Exception {
    MockHttpServletRequest request = request("/contributions");
    request.addHeader(CORR_HEADER, "   ");
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of(), true)
        .doFilter(request, response, mock(FilterChain.class));

    assertDenied(response, "NO_IDENTITY");
    assertTrue(response.getContentAsString().matches("(?s).*" + UUID_PATTERN + ".*"));
  }

  @Test
  void maliciousCorrelationHeader_isScrubbedToGeneratedId() throws Exception {
    MockHttpServletRequest request = identified("payments-service");
    request.addHeader(CORR_HEADER, "Bearer secret-token!!!");
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of("payments-service"), true)
        .doFilter(request, response, mock(FilterChain.class));

    assertDenied(response, "REVOKED_IDENTITY");
    assertTrue(response.getContentAsString().matches("(?s).*" + UUID_PATTERN + ".*"),
        response.getContentAsString());
  }

  @Test
  void denyBody_isStructuredJsonWithoutSecrets() throws Exception {
    MockHttpServletResponse response = response();

    filter(Set.of("payments-service"), Set.of(), false)
        .doFilter(request("/contributions"), response, mock(FilterChain.class));

    var body = new ObjectMapper().readTree(response.getContentAsString());
    assertEquals("NO_IDENTITY", body.get("code").asString());
    assertEquals("Caller identity is missing.", body.get("message").asString());
    assertTrue(body.get("correlationId").asString().matches(UUID_PATTERN));
  }
}
