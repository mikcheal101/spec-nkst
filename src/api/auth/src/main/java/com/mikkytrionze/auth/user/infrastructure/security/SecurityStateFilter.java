package com.mikkytrionze.auth.user.infrastructure.security;

import com.mikkytrionze.auth.common.application.exception.ApiErrorResponse;
import com.mikkytrionze.auth.common.infrastructure.observability.CredentialMetrics;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative DB-state gate. Runs after {@link AuthTokenFilter} has authenticated the
 * token; that filter owns signatures, expiry, revocation and claim shape. This filter only
 * decides whether the current database credential/profile state permits the route.
 *
 * <p>Rotation-incomplete accounts fail closed with authoritative {@code 403
 * ROTATION_REQUIRED} (auth-contract &sect;2.3; contracts win over research R-01).
 * Profile-only gating and unknown or undeterminable state fail closed with {@code 403
 * AUTH_SECURITY_STATE_REQUIRED}. Disabled/suspended/deleted accounts are denied with
 * {@code 401 AUTH_ACCOUNT_NOT_ELIGIBLE}.</p>
 *
 * <p>T099 (019 residual) — code scoping note. {@code 403 ROTATION_REQUIRED} is the sole
 * 019-mobile-facing gate (auth-contract &sect;2.3). The remaining codes are explicitly
 * scoped as pre-019 admin/legacy surfaces and retained unchanged under the additive-only
 * rule (011 identity-credentials contract plus pre-019 consumers pin them): {@code 403
 * AUTH_SECURITY_STATE_REQUIRED} for profile-only/undeterminable state, and {@code 401
 * AUTH_ACCOUNT_NOT_ELIGIBLE} for disabled/suspended/deleted/unknown accounts. The 019
 * mobile client only matches {@code status 403 + code ROTATION_REQUIRED} and treats every
 * other denial fail-closed, so these legacy codes never steer 019 navigation.</p>
 *
 * <p>T068 (019; auth-contract &sect;2.3; profile-contract &sect;3.4): the
 * rotation-gated allow-list reaches only the A2 rotation operation, the rotation
 * status read, refresh, sign-out, and sign-in. {@code PUT
 * /api/v1/auth/onboarding/profile} is denied with {@code 403 ROTATION_REQUIRED}
 * while rotation is incomplete — the A1/A2 rotation flow never needs it (A1
 * issues the limited session, A2 closes the gate; profile completion happens
 * after rotation, and the app opens onboarding only on A2 success). The profile
 * write stays reachable only for profile-only-gated accounts (rotation cleared,
 * profile still incomplete) so onboarding can complete.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SecurityStateFilter extends OncePerRequestFilter {

    /** Exact method/path pairs a rotation-gated account may still call. */
    private static final Set<String> ALLOWED_GATED_GET = Set.of(
            "/api/v1/auth/onboarding/status"
    );
    /**
     * Profile completion write. Never allow-listed while rotation-gated; reachable
     * only for profile-only-gated accounts (checked after evaluation, below).
     */
    private static final String ONBOARDING_PROFILE_PATH = "/api/v1/auth/onboarding/profile";
    private static final Set<String> ALLOWED_GATED_POST = Set.of(
            "/api/v1/auth/first-login/change-password",
            "/api/v1/auth/refresh",
            "/api/v1/auth/sign-out",
            "/api/v1/auth/sign-in"
    );

    private final UserRepository userRepository;
    private final CredentialLifecycleService credentialLifecycleService;
    private final CredentialAuditService credentialAuditService;
    private final CredentialMetrics credentialMetrics;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        // Machine scrape identity has no database account; the dedicated filter has
        // already restricted it to the exact actuator metrics path.
        if (Boolean.TRUE.equals(request.getAttribute(MetricsScrapeAuthFilter.AUTHENTICATED_ATTRIBUTE))) {
            filterChain.doFilter(request, response);
            return;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = gatePath(request);
        if (isAllowedWhileGated(request.getMethod(), path) || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        User user = userRepository.findByUsername(authentication.getName()).orElse(null);
        if (user == null) {
            deny(request, response, HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE",
                    "Account is not eligible for authentication", null);
            return;
        }
        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            credentialAuditService.record(CredentialAuditService.SECURITY_STATE_DENIED, user.getId(),
                    "DENIED", "ACCOUNT_NOT_ELIGIBLE", user.getId(), user.getUsername());
            credentialMetrics.gatedDenial("ACCOUNT_NOT_ELIGIBLE");
            deny(request, response, HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE",
                    "Account is not eligible for authentication", user);
            return;
        }

        CredentialLifecycleService.CredentialEvaluation evaluation;
        try {
            evaluation = credentialLifecycleService.evaluate(user, Instant.now());
        } catch (RuntimeException ex) {
            credentialAuditService.record(CredentialAuditService.SECURITY_STATE_DENIED, user.getId(),
                    "DENIED", "STATE_UNDETERMINABLE", user.getId(), user.getUsername());
            credentialMetrics.gatedDenial("STATE_UNDETERMINABLE");
            deny(request, response, HttpStatus.FORBIDDEN, "AUTH_SECURITY_STATE_REQUIRED",
                    "Security state must be resolved before this resource is available", user);
            return;
        }

        if (evaluation.rotationRequired()) {
            credentialAuditService.record(CredentialAuditService.SECURITY_STATE_DENIED, user.getId(),
                    "DENIED", "GATED_ROUTE", user.getId(), user.getUsername());
            credentialMetrics.gatedDenial("GATED_ROUTE");
            deny(request, response, HttpStatus.FORBIDDEN, "ROTATION_REQUIRED",
                    "Rotation is required before this resource is available", user);
            return;
        }

        if (evaluation.onboardingRequired()) {
            // Rotation has cleared but the profile gate is still armed: the
            // profile completion write stays reachable so onboarding can
            // complete. While rotation is still required the branch above has
            // already denied this write with ROTATION_REQUIRED.
            if (isProfileCompletionWrite(request)) {
                filterChain.doFilter(request, response);
                return;
            }
            credentialAuditService.record(CredentialAuditService.SECURITY_STATE_DENIED, user.getId(),
                    "DENIED", "GATED_ROUTE", user.getId(), user.getUsername());
            credentialMetrics.gatedDenial("GATED_ROUTE");
            deny(request, response, HttpStatus.FORBIDDEN, "AUTH_SECURITY_STATE_REQUIRED",
                    "Security state must be resolved before this resource is available", user);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isAllowedWhileGated(String method, String path) {
        if (method == null) return false;
        return switch (method.toUpperCase()) {
            case "GET" -> ALLOWED_GATED_GET.contains(path);
            case "POST" -> ALLOWED_GATED_POST.contains(path);
            default -> false;
        };
    }

    /**
     * T191 (019; Odin L4) — normalizes the path the allow-list matches on.
     * The servlet path is authoritative when present (it already excludes any
     * deployment context path); otherwise the context path is stripped from
     * the request URI. One trailing slash is trimmed so {@code .../refresh/}
     * and {@code .../refresh} gate identically. Anything undeterminable
     * resolves to the empty string, which matches nothing and therefore stays
     * fail-closed (denied) rather than fail-open.
     */
    private String gatePath(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isBlank()) {
            String uri = request.getRequestURI();
            String context = request.getContextPath();
            if (uri != null && context != null && !context.isEmpty() && uri.startsWith(context)) {
                path = uri.substring(context.length());
            } else {
                path = uri;
            }
        }
        if (path == null) {
            return "";
        }
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }

    private boolean isProfileCompletionWrite(HttpServletRequest request) {
        return "PUT".equalsIgnoreCase(request.getMethod())
                && ONBOARDING_PROFILE_PATH.equals(gatePath(request));
    }

    private void deny(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
                      String code, String message, User user) throws IOException {
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) correlationId = MDC.get("correlationId");
        if (correlationId == null || correlationId.isBlank()) correlationId = UUID.randomUUID().toString();
        response.setStatus(status.value());
        response.setContentType("application/json");
        response.setHeader("X-Correlation-ID", correlationId);
        log.warn("Security state denial {} {} for account {}", code, request.getRequestURI(),
                user == null ? null : user.getId());
        ApiErrorResponse body = ApiErrorResponse.of(status.value(), status.getReasonPhrase(), code,
                message, request.getRequestURI(), correlationId, null);
        // JSON error envelope with a fixed message; no HTML is written.
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
