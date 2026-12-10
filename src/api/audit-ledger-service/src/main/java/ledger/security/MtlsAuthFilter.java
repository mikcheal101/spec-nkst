package ledger.security;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Verifies producer identity with mutual TLS (FR-030).
 * Maps a verified certificate to a service name.
 * Denies each missing, invalid, or revoked identity with 401.
 * Certificates rotate every 90 days maximum (see mtls config).
 */
@Component
public class MtlsAuthFilter extends OncePerRequestFilter {

    private static final Logger LOG = LoggerFactory.getLogger(MtlsAuthFilter.class);

    static final String CERT_ATTRIBUTE = "jakarta.servlet.request.X509Certificate";
    static final String CN_HEADER = "X-Ssl-Client-CN";
    static final String VERIFIED_HEADER = "X-Ssl-Client-Verified";
    static final String CORRELATION_HEADER = "X-Correlation-Id";

    private static final Pattern SERVICE_NAME = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}$");
    private static final String ROLE_SERVICE = "ROLE_SERVICE";

    private final Set<String> allowedServices;
    private final Set<String> revokedServices;
    private final int maxCertAgeDays;

    public MtlsAuthFilter(
            @Value("#{'${ledger.mtls.allowed-services:}'.split(',')}") Set<String> allowedServices,
            @Value("#{'${ledger.mtls.revoked-services:}'.split(',')}") Set<String> revokedServices,
            @Value("${ledger.mtls.max-cert-age-days:90}") int maxCertAgeDays) {
        this.allowedServices = Set.copyOf(allowedServices);
        this.revokedServices = Set.copyOf(revokedServices);
        this.maxCertAgeDays = maxCertAgeDays;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator/health") || path.startsWith("/actuator/info");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String correlationId = correlationId(request);
        String serviceName = extractServiceName(request);
        if (serviceName == null) {
            deny(response, correlationId, "NO_IDENTITY");
            return;
        }
        if (isRevoked(serviceName)) {
            deny(response, correlationId, "REVOKED_IDENTITY");
            return;
        }
        PreAuthenticatedAuthenticationToken auth = new PreAuthenticatedAuthenticationToken(
                serviceName, "N/A", List.of(new SimpleGrantedAuthority(ROLE_SERVICE)));
        auth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(auth);
        chain.doFilter(request, response);
    }

    private String extractServiceName(HttpServletRequest request) {
        X509Certificate[] chain = (X509Certificate[]) request.getAttribute(CERT_ATTRIBUTE);
        if (chain != null && chain.length > 0) {
            return verifyChain(chain);
        }
        // The edge proxy must strip these headers; only trust them on the proxy connection.
        if (!"SUCCESS".equalsIgnoreCase(request.getHeader(VERIFIED_HEADER))) {
            return null;
        }
        return normalize(request.getHeader(CN_HEADER));
    }

    private String verifyChain(X509Certificate[] chain) {
        X509Certificate leaf = chain[0];
        try {
            leaf.checkValidity();
        } catch (CertificateExpiredException | CertificateNotYetValidException e) {
            return null;
        }
        if (isStale(leaf)) {
            return null;
        }
        if (!isChainTrusted(chain)) {
            return null;
        }
        return normalize(leaf.getSubjectX500Principal().getName());
    }

    private boolean isStale(X509Certificate leaf) {
        Date notBefore = leaf.getNotBefore();
        if (notBefore == null) {
            return true;
        }
        long ageMillis = System.currentTimeMillis() - notBefore.getTime();
        return ageMillis > TimeUnit.DAYS.toMillis(maxCertAgeDays);
    }

    protected boolean isChainTrusted(X509Certificate[] chain) {
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init((KeyStore) null);
            for (TrustManager manager : tmf.getTrustManagers()) {
                if (manager instanceof X509TrustManager trustManager) {
                    trustManager.checkClientTrusted(chain, "RSA");
                    return true;
                }
            }
            return false;
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }

    String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String candidate = raw.trim().toLowerCase();
        int cnIndex = candidate.lastIndexOf("cn=");
        if (cnIndex >= 0) {
            candidate = candidate.substring(cnIndex + 3).split("[,/]")[0].trim();
        }
        if (!SERVICE_NAME.matcher(candidate).matches()) {
            return null;
        }
        if (allowedServices != null && hasEntries(allowedServices)
                && !allowedServices.contains(candidate)) {
            return null;
        }
        return candidate;
    }

    boolean isRevoked(String serviceName) {
        return revokedServices != null && revokedServices.contains(serviceName);
    }

    private boolean hasEntries(Set<String> values) {
        return values.stream().anyMatch(v -> v != null && !v.isBlank());
    }

    private String correlationId(HttpServletRequest request) {
        String header = request.getHeader(CORRELATION_HEADER);
        if (header != null && !header.isBlank()) {
            return header.trim();
        }
        return UUID.randomUUID().toString();
    }

    private void deny(HttpServletResponse response, String correlationId, String code)
            throws IOException {
        SecurityContextHolder.clearContext();
        LOG.warn("mTLS deny code={} corr={}", code, correlationId);
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write("{\"code\":\"" + code
                + "\",\"message\":\"Producer identity required.\",\"correlationId\":\""
                + correlationId + "\"}");
    }

    int maxCertAgeDays() {
        return maxCertAgeDays;
    }
}
