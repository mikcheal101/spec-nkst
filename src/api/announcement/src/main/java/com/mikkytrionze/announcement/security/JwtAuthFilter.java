package com.mikkytrionze.announcement.security;

import com.mikkytrionze.announcement.shared.exception.ErrorResponse;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {
    /** Claim names and the access type, mirrored from api-service's AccessTokenGate. */
    private static final String TYPE_CLAIM = "type";
    private static final String ACCESS_TYPE = "access";
    private static final String UID_CLAIM = "uid";
    private static final String PERM_EPOCH_CLAIM = "perm_epoch";

    private final JwtUtil jwtUtil;
    private final TokenRevocationService revocationService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String corr = request.getHeader("X-Correlation-ID");
        if (corr == null || corr.isBlank()) corr = UUID.randomUUID().toString();
        MDC.put("correlationId", corr);
        response.setHeader("X-Correlation-ID", corr);
        try {
            String token = extract(request);
            if (StringUtils.hasText(token)) {
                String denial = evaluate(token);
                if (denial != null) { write401(request, response, corr, denial); return; }
                authenticate(token);
            }
            filterChain.doFilter(request, response);
        } finally { MDC.remove("correlationId"); }
    }

    /**
     * Admission rule for a bearer token, mirrored from api-service's {@code AccessTokenGate}:
     * a blacklisted {@code jti}, a non-access {@code type}, a present-but-unusable
     * {@code uid} or {@code perm_epoch}, or a stale permission epoch denies. A missing
     * {@code perm_epoch} stays tolerated for legacy tokens. Returns the 401 code, or
     * {@code null} when the token is admitted.
     */
    private String evaluate(String token) {
        if (!jwtUtil.validateJwt(token)) return "AUTH_UNAUTHORIZED";
        if (revocationService.isBlacklisted(jwtUtil.getTokenIdFromToken(token))) return "AUTH_TOKEN_REVOKED";
        Map<String, Object> claims;
        try {
            claims = jwtUtil.getAllClaims(token);
        } catch (RuntimeException malformed) {
            return "AUTH_TOKEN_STALE";
        }
        if (claims == null || !ACCESS_TYPE.equals(claims.get(TYPE_CLAIM))) return "AUTH_TOKEN_STALE";
        TokenIdentity identity = parseIdentity(claims);
        if (identity == null) return "AUTH_TOKEN_STALE";
        return revocationService.isEpochStale(identity.uid(), identity.epoch()) ? "AUTH_TOKEN_STALE" : null;
    }

    /** The verified identity claims of an access token; either may be absent. */
    private record TokenIdentity(Long uid, Long epoch) { }

    /**
     * Parses {@code uid} and {@code perm_epoch} independently: a present-but-unusable claim
     * of either kind makes the whole identity unusable ({@code null}), so a malformed epoch
     * can never mask a malformed uid. Absent claims stay {@code null} (legacy tolerance).
     */
    private static TokenIdentity parseIdentity(Map<String, Object> claims) {
        Long uid = parseIntegral(claims.get(UID_CLAIM));
        if (claims.containsKey(UID_CLAIM) && uid == null) return null;
        Long epoch = parseIntegral(claims.get(PERM_EPOCH_CLAIM));
        if (claims.containsKey(PERM_EPOCH_CLAIM) && epoch == null) return null;
        return new TokenIdentity(uid, epoch);
    }

    private void authenticate(String token) {
        String subject = jwtUtil.getSubject(token);
        List<?> raw = jwtUtil.getClaim(token, "authorities", List.class);
        List<SimpleGrantedAuthority> auths = raw == null ? List.of() : raw.stream().map(a -> new SimpleGrantedAuthority(String.valueOf(a))).toList();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(subject, null, auths));
    }

    /**
     * Exact integral parsing mirrored from api-service's {@code IdentityResolver}: an
     * integral {@link Number} that fits in a {@code long}, or a plain decimal string.
     * Fractional, NaN, overflowing, blank, or otherwise non-numeric values are unusable
     * ({@code null}).
     */
    private static Long parseIntegral(Object raw) {
        if (raw instanceof Number number) {
            if (number instanceof Long || number instanceof Integer
                    || number instanceof Short || number instanceof Byte) {
                return number.longValue();
            }
            try {
                return new BigDecimal(number.toString()).longValueExact();
            } catch (NumberFormatException | ArithmeticException unusable) {
                return null;
            }
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Long.valueOf(text.trim());
            } catch (NumberFormatException malformed) {
                return null;
            }
        }
        return null;
    }

    private void write401(HttpServletRequest request, HttpServletResponse response, String corr, String code) throws IOException {
        response.setStatus(401); response.setContentType("application/json"); response.setHeader("X-Correlation-ID", corr);
        response.getWriter().write(objectMapper.writeValueAsString(new ErrorResponse(Instant.now(),401,"Unauthorized",code,"Authentication required",request.getRequestURI(),corr,null)));
    }
    private String extract(HttpServletRequest request) {
        String h = request.getHeader(AuthHeaders.AUTHORIZATION);
        return h != null && h.startsWith(AuthHeaders.BEARER_PREFIX) ? h.substring(AuthHeaders.BEARER_PREFIX_LENGTH) : null;
    }
}
