package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.*;

/**
 * Applies the shared B1 matrix to signed auth tokens. Unknown or malformed security claims
 * are never permissive: they deny with {@code 401 AUTH_TOKEN_STALE}; rotation-incomplete
 * principals deny with authoritative {@code 403 ROTATION_REQUIRED} (contracts win); other
 * known gates deny with {@code 403 AUTH_SECURITY_STATE_REQUIRED}. No denial mutates state.
 *
 * <p>api-service hosts no pre-rotation endpoints (sign-in, refresh, forced rotation and
 * the login-flow rotation-status read all live in auth), so the exact-path allow-list is
 * intentionally empty here: every gated call fails closed. The authoritative inputs are
 * the signed security-state claims plus the permission-epoch staleness check in
 * {@link TokenRevocationService}; there is no local user table to consult.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final TokenRevocationService revocationService;
    private final SecurityStateReader securityStateReader;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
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
            String token = extracStringToken(request);
            if (StringUtils.hasText(token)) {
                if (!jwtUtil.validateJwt(token)) { writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED"); return; }
                String jti = jwtUtil.getTokenIdFromToken(token);
                if (revocationService.isBlacklisted(jti)) { writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_REVOKED"); return; }

                Map<String, Object> claims;
                try {
                    claims = jwtUtil.getAllClaims(token);
                } catch (Exception malformed) {
                    writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_STALE");
                    return;
                }

                Object uidObj = claims.get("uid");
                Object epochObj = claims.get("perm_epoch");
                Long uid = uidObj instanceof Number n ? n.longValue() : null;
                Long epoch = epochObj instanceof Number n ? n.longValue() : null;
                if (revocationService.isEpochStale(uid, epoch)) {
                    writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_STALE");
                    return;
                }

                SecurityStateReader.ReadResult read = securityStateReader.read(claims);
                if (!read.isValid()) {
                    writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_TOKEN_STALE");
                    return;
                }
                SecurityStateReader.SecurityState state = read.state();
                if ("EXPIRED".equals(state.credentialState())) {
                    writeError(request, response, correlationId, HttpStatus.UNAUTHORIZED, "AUTH_ACCOUNT_NOT_ELIGIBLE");
                    return;
                }
                if (state.mustChangePassword() || "TEMPORARY".equals(state.credentialState())) {
                    writeError(request, response, correlationId, HttpStatus.FORBIDDEN, "ROTATION_REQUIRED");
                    return;
                }
                if (state.onboardingRequired()
                        || !state.onboardingMissing().isEmpty()
                        || !"ACTIVE".equals(state.credentialState())) {
                    writeError(request, response, correlationId, HttpStatus.FORBIDDEN, "AUTH_SECURITY_STATE_REQUIRED");
                    return;
                }

                String subject = jwtUtil.getSubject(token);
                List<?> raw = jwtUtil.getClaim(token, "authorities", List.class);
                List<SimpleGrantedAuthority> authorities = raw == null ? List.of() : raw.stream().map(a -> new SimpleGrantedAuthority(a.toString())).toList();
                UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(subject, null, authorities);
                Map<String, Object> details = new HashMap<>();
                if (uid != null) details.put("uid", uid);
                Object churchIdObj = claims.get("churchId");
                if (churchIdObj instanceof Number number) details.put("churchId", number.longValue());
                else if (churchIdObj instanceof String text && !text.isBlank()) {
                    try {
                        details.put("churchId", Long.valueOf(text.trim()));
                    } catch (NumberFormatException notNumeric) {
                        // Non-numeric church claims stay out of the scope details.
                    }
                }
                authenticationToken.setDetails(details);
                SecurityContextHolder.getContext().setAuthentication(authenticationToken);
            }
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove("correlationId");
        }
    }

    private void writeError(HttpServletRequest request, HttpServletResponse response, String correlationId,
                            HttpStatus status, String code) throws IOException {
        // T044 scoped branch: the profile-contract envelope (status/error/message/requestId)
        // for /members/me/profile/** denials only. Every other path keeps the global shape.
        if (com.mikkytrionze.churchmanagement.member.api.MemberProfileErrorEnvelope.isProfilePath(request.getRequestURI())
                && (status == HttpStatus.UNAUTHORIZED || status == HttpStatus.FORBIDDEN)) {
            response.getWriter().write(objectMapper.writeValueAsString(
                    com.mikkytrionze.churchmanagement.member.api.MemberProfileErrorEnvelope.body(
                            status.value(), code, "Authentication required", correlationId, null,
                            null)));
            return;
        }
        response.setStatus(status.value());
        response.setContentType("application/json");
        response.setHeader("X-Correlation-ID", correlationId);
        ErrorResponse body = ErrorResponse.builder().timestamp(Instant.now()).status(status.value())
                .error(status.getReasonPhrase()).code(code)
                .message("Authentication required").path(request.getRequestURI()).correlationId(correlationId).build();
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }

    public String extracStringToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (bearerToken != null && bearerToken.startsWith(BearerAuthScheme.BEARER_PREFIX))
            return bearerToken.substring(BearerAuthScheme.BEARER_PREFIX_LENGTH);
        return null;
    }
}
