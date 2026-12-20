package contrib.security;

import contrib.config.CorrelationResolver;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import tools.jackson.databind.ObjectMapper;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/** mTLS producer identity. Fail closed: header identity needs the
 * trust-headers flag and an empty allow-list always denies with 401. */
@Component
public class MtlsAuthFilter extends OncePerRequestFilter {

    private static final Logger LOG = LoggerFactory.getLogger(MtlsAuthFilter.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    static final String CERT_ATTRIBUTE = "jakarta.servlet.request.X509Certificate";
    static final String CN_HEADER = "X-Ssl-Client-CN";
    static final String VERIFIED_HEADER = "X-Ssl-Client-Verified";

    private static final Pattern SERVICE_NAME = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}$");
    private static final String ROLE_SERVICE = "ROLE_SERVICE";
    private static final Map<String, String> DENY_MESSAGES = Map.of(
            "NO_IDENTITY", "Caller identity is missing.",
            "REVOKED_IDENTITY", "Caller identity is revoked.");
    // The Error schema requires a non-null message for every served code.
    private static final String DEFAULT_DENY_MESSAGE = "Request denied.";

    private final Set<String> allowedServices;
    private final Set<String> revokedServices;
    private final int maxCertAgeDays;
    private final boolean trustHeaders;

    record DenyBody(String code, String message, String correlationId) {}

    public MtlsAuthFilter(
            @Value("#{'${contrib.mtls.allowed-services:}'.split(',')}") Set<String> allowedServices,
            @Value("#{'${contrib.mtls.revoked-services:}'.split(',')}") Set<String> revokedServices,
            @Value("${contrib.mtls.max-cert-age-days:90}") int maxCertAgeDays,
            @Value("${contrib.mtls.trust-headers:false}") boolean trustHeaders) {
        this.allowedServices = clean(allowedServices);
        this.revokedServices = clean(revokedServices);
        this.maxCertAgeDays = maxCertAgeDays;
        this.trustHeaders = trustHeaders;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator/health") || path.startsWith("/actuator/info");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String correlationId = CorrelationResolver.resolve(request);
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
        if (!trustHeaders) {
            return null;
        }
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
        return notBefore == null || System.currentTimeMillis() - notBefore.getTime()
                > TimeUnit.DAYS.toMillis(maxCertAgeDays);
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
        // Empty allow-list denies everything: never skip the check.
        if (!allowedServices.contains(candidate)) {
            return null;
        }
        return candidate;
    }

    boolean isRevoked(String serviceName) {
        return revokedServices.contains(serviceName);
    }

    // Drops blanks so only explicit entries can ever authorize a service.
    private static Set<String> clean(Set<String> values) {
        Set<String> names = new HashSet<>();
        if (values != null) {
            for (String entry : values) {
                if (entry != null && !entry.isBlank()) {
                    names.add(entry.trim());
                }
            }
        }
        return Set.copyOf(names);
    }

    // Package-private so the deny body can be unit-tested with an unmapped code.
    void deny(HttpServletResponse response, String correlationId, String code)
            throws IOException {
        SecurityContextHolder.clearContext();
        LOG.warn("mTLS deny code={} corr={}", code, correlationId);
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write(MAPPER.writeValueAsString(
                new DenyBody(code, DENY_MESSAGES.getOrDefault(code, DEFAULT_DENY_MESSAGE), correlationId)));
    }
}
