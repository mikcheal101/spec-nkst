package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import contrib.security.MtlsAuthFilter;
import jakarta.servlet.FilterChain;
import java.security.KeyStore;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import javax.security.auth.x500.X500Principal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

// US1 producer identity, certificate-chain paths: a valid chain maps the
// certificate subject to a service, while expired, not-yet-valid, stale or
// untrusted chains all deny with 401. Header paths live in
// MtlsAuthFilterTest.
class MtlsAuthFilterChainTest {

  private static final String CERT_ATTR = "jakarta.servlet.request.X509Certificate";
  private static final String CN_HEADER = "X-Ssl-Client-CN";
  private static final String VERIFIED_HEADER = "X-Ssl-Client-Verified";

  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  private static MockHttpServletRequest request(String path) {
    return new MockHttpServletRequest("GET", path);
  }

  private static MockHttpServletResponse response() {
    return new MockHttpServletResponse();
  }

  private static X509Certificate certificate(Date notBefore, String dn) {
    X509Certificate cert = mock(X509Certificate.class);
    when(cert.getNotBefore()).thenReturn(notBefore);
    when(cert.getSubjectX500Principal()).thenReturn(new X500Principal(dn));
    return cert;
  }

  private static void assertDenied(MockHttpServletResponse response, String code)
      throws Exception {
    assertEquals(401, response.getStatus());
    assertTrue(response.getContentAsString().contains("\"code\":\"" + code + "\""),
        response.getContentAsString());
  }

  private static void assertChainDenied(X509Certificate leaf) throws Exception {
    MockHttpServletRequest request = request("/contributions");
    request.setAttribute(CERT_ATTR, new X509Certificate[] {leaf});
    FilterChain chain = mock(FilterChain.class);
    MockHttpServletResponse response = response();

    new TestFilter(Set.of("payments-service"), Set.of(), 90, true)
        .doFilter(request, response, chain);

    verifyNoInteractions(chain);
    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void emptyChain_fallsBackToVerifiedHeader() throws Exception {
    MockHttpServletRequest request = request("/contributions");
    request.addHeader(VERIFIED_HEADER, "SUCCESS");
    request.addHeader(CN_HEADER, "payments-service");
    request.setAttribute(CERT_ATTR, new X509Certificate[0]);
    FilterChain chain = mock(FilterChain.class);

    new MtlsAuthFilter(Set.of("payments-service"), Set.of(), 90, true)
        .doFilter(request, response(), chain);

    verify(chain).doFilter(eq(request), any());
  }

  @Test
  void emptyAllowList_deniesTrustedChain() throws Exception {
    X509Certificate leaf = certificate(new Date(), "CN=payments-service");
    MockHttpServletRequest request = request("/contributions");
    request.setAttribute(CERT_ATTR, new X509Certificate[] {leaf});
    FilterChain chain = mock(FilterChain.class);
    TestFilter filter = new TestFilter(Set.of(), Set.of(), 90, true);
    filter.trustOverride = true;
    MockHttpServletResponse response = response();

    filter.doFilter(request, response, chain);

    verifyNoInteractions(chain);
    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void trustedFreshChain_authenticatesCertificateSubject() throws Exception {
    X509Certificate leaf = certificate(new Date(), "CN=payments-service");
    MockHttpServletRequest request = request("/contributions");
    request.setAttribute(CERT_ATTR, new X509Certificate[] {leaf});
    FilterChain chain = mock(FilterChain.class);
    TestFilter filter = new TestFilter(Set.of("payments-service"), Set.of(), 90, false);
    filter.trustOverride = true;

    filter.doFilter(request, response(), chain);

    verify(chain).doFilter(eq(request), any());
    assertEquals("payments-service",
        SecurityContextHolder.getContext().getAuthentication().getName());
  }

  @Test
  void expiredChain_denies() throws Exception {
    X509Certificate leaf = certificate(new Date(), "CN=payments-service");
    doThrow(new CertificateExpiredException()).when(leaf).checkValidity();

    assertChainDenied(leaf);
  }

  @Test
  void notYetValidChain_denies() throws Exception {
    X509Certificate leaf = certificate(new Date(), "CN=payments-service");
    doThrow(new CertificateNotYetValidException()).when(leaf).checkValidity();

    assertChainDenied(leaf);
  }

  @Test
  void staleChain_denies() throws Exception {
    Date old = new Date(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(91));

    assertChainDenied(certificate(old, "CN=payments-service"));
  }

  @Test
  void chainWithoutNotBefore_isStale() throws Exception {
    assertChainDenied(certificate(null, "CN=payments-service"));
  }

  @Test
  void untrustedChain_denies() throws Exception {
    MockHttpServletRequest request = request("/contributions");
    request.setAttribute(CERT_ATTR,
        new X509Certificate[] {certificate(new Date(), "CN=payments-service")});
    MockHttpServletResponse response = response();

    new MtlsAuthFilter(Set.of("payments-service"), Set.of(), 90, false)
        .doFilter(request, response, mock(FilterChain.class));

    assertDenied(response, "NO_IDENTITY");
  }

  @Test
  void defaultTrustStore_trustsItsOwnAuthorities() throws Exception {
    TrustManagerFactory factory =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    factory.init((KeyStore) null);
    X509TrustManager manager = Arrays.stream(factory.getTrustManagers())
        .filter(X509TrustManager.class::isInstance)
        .map(X509TrustManager.class::cast)
        .findFirst()
        .orElseThrow();
    List<X509Certificate> authorities = List.of(manager.getAcceptedIssuers());

    TestFilter filter = new TestFilter(Set.of("payments-service"), Set.of(), 90, false);
    boolean accepted = authorities.stream()
        .anyMatch(ca -> filter.realTrust(new X509Certificate[] {ca}));

    assertTrue(accepted, "default trust store must accept one of its own authorities");
  }

  // Exposes the protected trust check and lets chain tests force the
  // trusted outcome without depending on the host trust store.
  private static final class TestFilter extends MtlsAuthFilter {

    private Boolean trustOverride;

    TestFilter(Set<String> allowed, Set<String> revoked, int maxCertAgeDays, boolean trust) {
      super(allowed, revoked, maxCertAgeDays, trust);
    }

    @Override
    protected boolean isChainTrusted(X509Certificate[] chain) {
      if (trustOverride != null) {
        return trustOverride;
      }
      return super.isChainTrusted(chain);
    }

    boolean realTrust(X509Certificate[] chain) {
      return super.isChainTrusted(chain);
    }
  }
}
