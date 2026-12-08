package com.mikkytrionze.auth.user.infrastructure.security;

import com.mikkytrionze.auth.common.application.exception.ApiErrorResponse;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.domain.service.TokenBlacklistService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Token authenticity and B1 claim validation only. Gate decisions (403) and account
 * eligibility belong to {@link SecurityStateFilter}, which runs after this filter.
 *
 * <p>T099 (019 residual) — {@code AUTH_TOKEN_REVOKED}/{@code AUTH_TOKEN_STALE} are
 * explicitly scoped as pre-019 token-integrity signals (011 identity-credentials contract).
 * They are retained unchanged under the additive-only rule: pre-019 consumers and the
 * 011 OpenAPI/error envelopes pin them, and the 019 mobile client treats any filter-level
 * 401 on a protected route as session-expiry regardless of the code slot. The 019
 * contract's session codes are {@code UNAUTHENTICATED}/{@code INVALID_CREDENTIALS} at
 * the A1/A2/A3 operations; this filter's codes stay as internal integrity signals and
 * are never the 019 rotation gate (only {@code 403 ROTATION_REQUIRED} from
 * {@code SecurityStateFilter} is).</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthTokenFilter extends OncePerRequestFilter {

    private static final Set<String> CREDENTIAL_STATES = Set.of("TEMPORARY", "ACTIVE", "EXPIRED");
    private static final Set<String> ONBOARDING_REQUIREMENTS = Set.of("PASSWORD", "PROFILE");
    private static final List<String> REQUIRED_SECURITY_CLAIMS = List.of(
            SecurityState.CLAIM_MUST_CHANGE_PASSWORD,
            SecurityState.CLAIM_ONBOARDING_REQUIRED,
            SecurityState.CLAIM_ONBOARDING_MISSING,
            SecurityState.CLAIM_CREDENTIAL_STATE,
            SecurityState.CLAIM_CREDENTIAL_EPOCH,
            SecurityState.CLAIM_SECURITY_STATE_VERSION);

    private final JwtUtil jwtUtil;
    private final UserDetailsService userDetailsService;
    private final TokenBlacklistService tokenBlacklistService;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        // The scrape credential is not a user JWT; its filter already authenticated the
        // exact /actuator/prometheus path. Never re-validate that bearer value as a JWT.
        if (Boolean.TRUE.equals(request.getAttribute(MetricsScrapeAuthFilter.AUTHENTICATED_ATTRIBUTE))) {
            filterChain.doFilter(request, response);
            return;
        }
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) correlationId = UUID.randomUUID().toString();
        MDC.put("correlationId", correlationId);
        response.setHeader("X-Correlation-ID", correlationId);
        try {
            String jwt = parseJwt(request);
            if (jwt != null) {
                if (!jwtUtil.validateJwt(jwt)) {
                    writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED", "Authentication required");
                    return;
                }
                String jti = jwtUtil.getTokenIdFromToken(jwt);
                if (tokenBlacklistService.isBlacklisted(jti)) {
                    writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED", "Authentication required");
                    return;
                }

                Map<String, Object> claims;
                try {
                    claims = jwtUtil.getAllClaims(jwt);
                } catch (Exception malformed) {
                    writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_STALE", "Authentication required");
                    return;
                }
                if (!hasValidSecurityClaims(claims)) {
                    writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_STALE", "Authentication required");
                    return;
                }

                String username = jwtUtil.getUsernameFromToken(jwt);
                User user = userRepository.findByUsername(username).orElse(null);
                if (user != null) {
                    long epoch = ((Number) claims.get(SecurityState.CLAIM_CREDENTIAL_EPOCH)).longValue();
                    if (epoch != user.getCredentialStateVersion()) {
                        writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_STALE", "Authentication required");
                        return;
                    }
                    Object permEpoch = claims.get("perm_epoch");
                    if (permEpoch instanceof Number number && number.longValue() != user.getPermissionEpoch()) {
                        writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_STALE", "Authentication required");
                        return;
                    }
                }

                UserDetails userDetails = userDetailsService.loadUserByUsername(username);
                UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(
                        userDetails, null, userDetails.getAuthorities());
                SecurityContextHolder.getContext().setAuthentication(authenticationToken);
            }
        } catch (Exception e) {
            log.error("Cannot set user authentication: {}", e.getMessage());
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove("correlationId");
        }
    }

    /** B1 shape validation: every required claim present, typed and in a known domain. */
    private boolean hasValidSecurityClaims(Map<String, Object> claims) {
        if (claims == null || !claims.keySet().containsAll(REQUIRED_SECURITY_CLAIMS)) return false;
        Object version = claims.get(SecurityState.CLAIM_SECURITY_STATE_VERSION);
        if (!(version instanceof Number number) || number.longValue() != SecurityState.SECURITY_STATE_VERSION) {
            return false;
        }
        if (!(claims.get(SecurityState.CLAIM_MUST_CHANGE_PASSWORD) instanceof Boolean)) return false;
        if (!(claims.get(SecurityState.CLAIM_ONBOARDING_REQUIRED) instanceof Boolean)) return false;
        if (!(claims.get(SecurityState.CLAIM_CREDENTIAL_EPOCH) instanceof Number)) return false;

        Object missing = claims.get(SecurityState.CLAIM_ONBOARDING_MISSING);
        if (!(missing instanceof List<?> missingList)) return false;
        for (Object item : missingList) {
            if (!(item instanceof String text) || !ONBOARDING_REQUIREMENTS.contains(text)) return false;
        }
        Object credentialState = claims.get(SecurityState.CLAIM_CREDENTIAL_STATE);
        return credentialState instanceof String text && CREDENTIAL_STATES.contains(text);
    }

    private void writeError(HttpServletRequest request, HttpServletResponse response, String correlationId, HttpStatus status, String code, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/json");
        response.setHeader("X-Correlation-ID", correlationId);
        ApiErrorResponse body = ApiErrorResponse.of(status.value(), status.getReasonPhrase(), code, message, request.getRequestURI(), correlationId, null);
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }

    private String parseJwt(HttpServletRequest request) {
        String headerAuth = request.getHeader("Authorization");
        if (headerAuth != null && headerAuth.startsWith("Bearer")) {
            return headerAuth.substring("Bearer".length() + 1);
        }
        return null;
    }
}
