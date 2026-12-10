package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.FilterChain;
import java.lang.reflect.Field;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.security.auth.x500.X500Principal;
import ledger.security.MtlsAuthFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

// Branch-gap tests for MtlsAuthFilter (feature 021-audit-log-ledger).
// Covers JaCoCo misses in extractServiceName/verifyChain/normalize/isRevoked/
// hasEntries/correlationId. Plain JUnit 5 + Mockito, no container.
class MtlsAuthFilterBranchesTest {

  private static final String CERT_ATTR = "jakarta.servlet.request.X509Certificate";

  @BeforeEach
  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  private MtlsAuthFilter openFilter() {
    return new MtlsAuthFilter(Set.of(""), Set.of(""), 90);
  }

  private X509Certificate validLeaf(String dn) {
    X509Certificate leaf = mock(X509Certificate.class);
    when(leaf.getSubjectX500Principal()).thenReturn(new X500Principal(dn));
    when(leaf.getNotBefore()).thenReturn(new Date());
    return leaf;
  }

  private MtlsAuthFilter trustingFilter() {
    return new MtlsAuthFilter(Set.of(""), Set.of(""), 90) {
      @Override
      protected boolean isChainTrusted(X509Certificate[] chain) {
        return true;
      }
    };
  }

  private void setField(Object target, String name, Object value) throws Exception {
    Field f = MtlsAuthFilter.class.getDeclaredField(name);
    f.setAccessible(true);
    f.set(target, value);
  }

  private MockHttpServletRequest requestWithChain(X509Certificate[] chain) {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    if (chain != null) {
      request.setAttribute(CERT_ATTR, chain);
    }
    return request;
  }

  @Test
  void x509ValidChainAuthenticates() throws Exception {
    MockHttpServletRequest request =
        requestWithChain(new X509Certificate[] {validLeaf("CN=ledger-writer")});
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    FilterChain chain = (req, res) -> called.set(true);
    trustingFilter().doFilter(request, response, chain);
    assertTrue(called.get());
    assertEquals("ledger-writer",
        SecurityContextHolder.getContext().getAuthentication().getPrincipal());
  }

  @Test
  void x509ExpiredDenied() throws Exception {
    X509Certificate leaf = validLeaf("CN=ledger-writer");
    doThrow(new CertificateExpiredException()).when(leaf).checkValidity();
    MockHttpServletRequest request = requestWithChain(new X509Certificate[] {leaf});
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    openFilter().doFilter(request, response, (req, res) -> called.set(true));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(!called.get());
  }

  @Test
  void x509NotYetValidDenied() throws Exception {
    X509Certificate leaf = validLeaf("CN=ledger-writer");
    doThrow(new CertificateNotYetValidException()).when(leaf).checkValidity();
    MockHttpServletRequest request = requestWithChain(new X509Certificate[] {leaf});
    MockHttpServletResponse response = new MockHttpServletResponse();
    openFilter().doFilter(request, response, (req, res) -> {});
    assertEquals(401, response.getStatus());
  }

  @Test
  void x509InvalidChainIgnoresHeaderFallback() throws Exception {
    X509Certificate leaf = validLeaf("CN=ledger-writer");
    doThrow(new CertificateExpiredException()).when(leaf).checkValidity();
    MockHttpServletRequest request = requestWithChain(new X509Certificate[] {leaf});
    request.addHeader("X-Ssl-Client-Verified", "SUCCESS");
    request.addHeader("X-Ssl-Client-CN", "ledger-writer");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    openFilter().doFilter(request, response, (req, res) -> called.set(true));
    assertEquals(401, response.getStatus());
    assertTrue(!called.get());
  }

  @Test
  void emptyChainWithoutHeadersDenied() throws Exception {
    MockHttpServletRequest request = requestWithChain(new X509Certificate[0]);
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    openFilter().doFilter(request, response, (req, res) -> called.set(true));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(!called.get());
  }

  @Test
  void unverifiedHeaderWithCnDenied() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    request.addHeader("X-Ssl-Client-Verified", "FAILED");
    request.addHeader("X-Ssl-Client-CN", "ledger-writer");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    openFilter().doFilter(request, response, (req, res) -> called.set(true));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(!called.get());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }

  @Test
  void noVerifiedHeaderWithCnDenied() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    request.addHeader("X-Ssl-Client-CN", "ledger-writer");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    openFilter().doFilter(request, response, (req, res) -> called.set(true));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(!called.get());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }

  @Test
  void staleLeafDenied() throws Exception {
    X509Certificate leaf = validLeaf("CN=ledger-writer");
    when(leaf.getNotBefore())
        .thenReturn(Date.from(Instant.now().minus(Duration.ofDays(200))));
    MockHttpServletRequest request = requestWithChain(new X509Certificate[] {leaf});
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    openFilter().doFilter(request, response, (req, res) -> called.set(true));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(!called.get());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }

  @Test
  void nullNotBeforeDenied() throws Exception {
    X509Certificate leaf = validLeaf("CN=ledger-writer");
    when(leaf.getNotBefore()).thenReturn(null);
    MockHttpServletRequest request = requestWithChain(new X509Certificate[] {leaf});
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    openFilter().doFilter(request, response, (req, res) -> called.set(true));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(!called.get());
  }

  @Test
  void unknownIssuerDenied() throws Exception {
    X509Certificate leaf = validLeaf("CN=ledger-writer");
    MockHttpServletRequest request = requestWithChain(new X509Certificate[] {leaf});
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    openFilter().doFilter(request, response, (req, res) -> called.set(true));
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
    assertTrue(!called.get());
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }

  @Test
  void successWithoutCnDenies() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    request.addHeader("X-Ssl-Client-Verified", "SUCCESS");
    MockHttpServletResponse response = new MockHttpServletResponse();
    openFilter().doFilter(request, response, (req, res) -> {});
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("NO_IDENTITY"));
  }

  @Test
  void nullAllowedServicesPermitsAny() throws Exception {
    MtlsAuthFilter filter = openFilter();
    setField(filter, "allowedServices", null);
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    request.addHeader("X-Ssl-Client-Verified", "SUCCESS");
    request.addHeader("X-Ssl-Client-CN", "any-service");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    filter.doFilter(request, response, (req, res) -> called.set(true));
    assertTrue(called.get());
  }

  @Test
  void nullRevokedServicesNeverRevoked() throws Exception {
    MtlsAuthFilter filter = openFilter();
    setField(filter, "revokedServices", null);
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    request.addHeader("X-Ssl-Client-Verified", "SUCCESS");
    request.addHeader("X-Ssl-Client-CN", "ledger-writer");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    filter.doFilter(request, response, (req, res) -> called.set(true));
    assertTrue(called.get());
  }

  @Test
  void allowlistWithOnlyNullTreatedAsEmpty() throws Exception {
    MtlsAuthFilter filter = openFilter();
    Set<String> withNull = new HashSet<>(Collections.singleton(null));
    setField(filter, "allowedServices", withNull);
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    request.addHeader("X-Ssl-Client-Verified", "SUCCESS");
    request.addHeader("X-Ssl-Client-CN", "ledger-writer");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicBoolean called = new AtomicBoolean();
    filter.doFilter(request, response, (req, res) -> called.set(true));
    assertTrue(called.get());
  }

  @Test
  void blankCorrelationIdGeneratesUuid() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/entries");
    request.addHeader("X-Correlation-Id", "   ");
    MockHttpServletResponse response = new MockHttpServletResponse();
    openFilter().doFilter(request, response, (req, res) -> {});
    assertEquals(401, response.getStatus());
    String body = response.getContentAsString();
    assertTrue(body.contains("correlationId"));
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }
}
