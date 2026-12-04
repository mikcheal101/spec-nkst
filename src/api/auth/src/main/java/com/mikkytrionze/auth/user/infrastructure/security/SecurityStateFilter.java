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
 * <p>Unknown or undeterminable state fails closed with {@code 403 AUTH_SECURITY_STATE_REQUIRED}.
 * Disabled/suspended/deleted accounts are denied with {@code 401 AUTH_ACCOUNT_NOT_ELIGIBLE}.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SecurityStateFilter extends OncePerRequestFilter {

    /** Exact method/path pairs a gated account may still call. */
    private static final Set<String> ALLOWED_GATED_GET = Set.of(
            "/api/v1/auth/onboarding/status"
    );
    private static final Set<String> ALLOWED_GATED_PUT = Set.of(
            "/api/v1/auth/onboarding/profile"
    );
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

        String path = request.getRequestURI();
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

        if (evaluation.onboardingRequired()) {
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
            case "PUT" -> ALLOWED_GATED_PUT.contains(path);
            case "POST" -> ALLOWED_GATED_POST.contains(path);
            default -> false;
        };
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
