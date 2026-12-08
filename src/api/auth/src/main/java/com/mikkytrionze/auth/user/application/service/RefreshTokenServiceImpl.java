package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.user.api.request.RefreshTokenRequest;
import com.mikkytrionze.auth.user.api.response.RefreshTokenResponse;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.RefreshToken;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.RefreshTokenRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.domain.service.RefreshTokenService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenServiceImpl implements RefreshTokenService {
    @Value("${jwt.refreshExpiration:604800000}")
    private Long refreshExpirationMs;
    @Value("${auth.access-token.ttl-minutes:15}")
    private long accessTtlMinutes;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtUtil jwtUtil;
    // T089/T094 (019; FR-012/FR-014/FR-015): refresh runs through the 019
    // member limiter — per-principal plus per-source Redis buckets, fail-closed
    // 429 with Retry-After and no state change — never the fail-open common
    // limiter. The limiter itself writes no audit row (Redis counters only);
    // this layer records exactly one rate_limited row on denial (T095,
    // mirroring A1/A2 in FirstLoginController). No account principal exists
    // before the token lookup, so the principal bucket is namespaced per
    // refresh source while the source bucket stays shared with sign-in
    // for cross-endpoint abuse correlation.
    private final RateLimitService rateLimitService;
    private final AuditLogService auditLogService;
    private final CredentialLifecycleService credentialLifecycleService;

    @Override
    @Transactional
    public RefreshToken createRefreshToken(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> {
                    // T094 (019; FR-015): non-disclosing. An unknown username
                    // shares the exact 401 INVALID_CREDENTIALS shape and message
                    // as every other refresh denial, and the audit row carries
                    // no username-existence signal.
                    HttpServletRequest req = currentRequest();
                    String ip = req != null ? req.getRemoteAddr() : "unknown";
                    String ua = req != null ? req.getHeader("User-Agent") : null;
                    auditLogService.record("AUTH_REFRESH", "USER", null, "DENIED", "INVALID_CREDENTIALS", null, null, null, null, ip, ua);
                    return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
                });
        String familyId = UUID.randomUUID().toString();
        RefreshToken token = issue(user, familyId, null);
        return refreshTokenRepository.save(token);
    }

    @Override
    public Boolean isTokenExpired(RefreshToken refreshToken) {
        return refreshToken.getExpiryDate().isBefore(Instant.now()) || refreshToken.getRevokedAt() != null;
    }

    @Override
    @Transactional
    public RefreshTokenResponse getRefreshToken(RefreshTokenRequest refreshTokenRequest) {
        HttpServletRequest req = currentRequest();
        String ip = req != null ? req.getRemoteAddr() : "unknown";
        String ua = req != null ? req.getHeader("User-Agent") : null;
        try {
            rateLimitService.checkSignIn("refresh:" + ip, ip);
        } catch (ApiException limited) {
            // T095 (019; FR-012/FR-014): mirror A1/A2 in FirstLoginController.
            // The fail-closed 429 keeps its Retry-After details, changes no
            // state, and records exactly one rate_limited audit row at this
            // layer (the limiter itself writes no row). The row carries no
            // token/user-existence signal.
            auditLogService.record("AUTH_REFRESH", "USER", null, "DENIED", "RATE_LIMITED", null, null, null, null, ip, ua);
            throw limited;
        }
        String requestToken = refreshTokenRequest.getRefreshToken();
        // T174 (019; Odin H2) — the refresh row is re-read under a
        // pessimistic write lock so two threads racing the same token
        // serialize: exactly one mints a successor, the other observes the
        // winner's rotation stamp and takes the reuse path below. A lock
        // timeout (the winner still holds the row) is indistinguishable
        // from reuse — fail closed the same way (revoke the family, generic
        // 401), never by minting a second successor.
        RefreshToken token;
        try {
            token = refreshTokenRepository.findByTokenForUpdate(requestToken)
                    .orElseThrow(() -> {
                        // T094 (019; FR-015): non-disclosing. An unknown token
                        // shares the exact 401 INVALID_CREDENTIALS shape and
                        // message as every other refresh denial, and the audit row
                        // carries no token/user-existence signal.
                        auditLogService.record("AUTH_REFRESH", "USER", null, "DENIED", "INVALID_CREDENTIALS", null, null, null, null, ip, ua);
                        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
                    });
        } catch (jakarta.persistence.PersistenceException | org.springframework.dao.PessimisticLockingFailureException lockTimeout) {
            // T174 lock-timeout → reuse path: the row is contended because a
            // concurrent refresh holds it. (Catches the JPA lock failures —
            // PessimisticLockException plus, since JPA 3.2, its former
            // sibling LockTimeoutException, via PersistenceException — and
            // Spring's translated PessimisticLockingFailureException.)
            // Revoke whatever the last committed state shows for the family
            // (fail-closed), then deny non-disclosing. A plain non-locking
            // read cannot block on the winner's write lock, so this stays fast.
            log.warn("Refresh token row lock timeout, failing closed as reuse: {}", lockTimeout.getMessage());
            refreshTokenRepository.findByToken(requestToken)
                    .ifPresent(contended -> revokeFamily(contended.getFamilyId(), "REUSE_DETECTED"));
            auditLogService.record("AUTH_REFRESH", "USER", null, "DENIED", "INVALID_CREDENTIALS", null, null, null, null, ip, ua);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }

        if (token.getRevokedAt() != null || token.getRotatedAt() != null) {
            // reuse detection: revoke the family fail-closed, but the wire
            // response and audit row stay non-disclosing (T094; FR-015) —
            // reuse is indistinguishable from unknown or expired tokens.
            revokeFamily(token.getFamilyId(), "REUSE_DETECTED");
            auditLogService.record("AUTH_REFRESH", "USER", null, "DENIED", "INVALID_CREDENTIALS", null, null, null, null, ip, ua);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        if (isTokenExpired(token)) {
            token.setRevokedAt(Instant.now());
            token.setRevocationReason("EXPIRED");
            refreshTokenRepository.save(token);
            // T094 (019; FR-015): non-disclosing. Expiry is indistinguishable
            // from unknown or reused tokens on the wire and in audit.
            auditLogService.record("AUTH_REFRESH", "USER", null, "DENIED", "INVALID_CREDENTIALS", null, null, null, null, ip, ua);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        // Re-derive credential/profile state from the database on every refresh; a refresh
        // must never clear a gate or trust state baked into the previous token.
        User user = token.getUser();
        if (user == null || user.getUsername() == null) {
            // T089 (019; FR-015): non-disclosing. A missing token owner
            // shares the exact 401 INVALID_CREDENTIALS shape and message as
            // every other refresh denial, and the audit row carries no
            // username-existence signal.
            auditLogService.record("AUTH_REFRESH", "USER", null, "DENIED", "INVALID_CREDENTIALS", null, null, null, null, ip, ua);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        user = userRepository.findByUsername(user.getUsername()).orElse(null);
        if (user == null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            // T089 (019; FR-015): non-disclosing. Unknown, deleted,
            // disabled, suspended, and locked accounts share the exact 401
            // INVALID_CREDENTIALS shape and message as unknown tokens and
            // wrong passwords, and the audit row carries no
            // username-existence signal.
            auditLogService.record("AUTH_REFRESH", "USER", null, "DENIED", "INVALID_CREDENTIALS", null, null, null, null, ip, ua);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        // T108 (019; FR-015): lifecycle denials never leak to the wire. The
        // unwrapped assertCanAuthenticate AUTH_* codes
        // (AUTH_TEMPORARY_CREDENTIAL_EXPIRED / AUTH_ACCOUNT_NOT_ELIGIBLE) map to
        // the exact non-disclosing 401 INVALID_CREDENTIALS shape shared by every
        // other refresh denial. The audit row keeps the internal reason
        // (CREDENTIAL_EXPIRED_DENIED vs ACCOUNT_NOT_ELIGIBLE) with no
        // token/user-existence signal (T125: nulls, IP/source kept).
        try {
            credentialLifecycleService.assertCanAuthenticate(user, Instant.now());
        } catch (ApiException denied) {
            String reason = "AUTH_TEMPORARY_CREDENTIAL_EXPIRED".equals(denied.getCode())
                    ? "CREDENTIAL_EXPIRED_DENIED"
                    : "ACCOUNT_NOT_ELIGIBLE";
            auditLogService.record("AUTH_REFRESH", "USER", null, "DENIED", reason, null, null, null, null, ip, ua);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        CredentialEvaluation evaluation = credentialLifecycleService.evaluate(user, Instant.now());
        String oldJti = token.getTokenJti();
        token.setRotatedAt(Instant.now());
        token.setRevokedAt(Instant.now());
        token.setRevocationReason("ROTATED");
        RefreshToken next = issue(user, token.getFamilyId(), oldJti);
        token.setReplacedByJti(next.getTokenJti());
        refreshTokenRepository.save(token);
        refreshTokenRepository.save(next);

        Set<String> authorities = user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .map(p -> p.getKey() != null ? p.getKey() : p.getName())
                .collect(Collectors.toSet());
        long ttlMs = accessTtlMinutes * 60 * 1000;
        Map<String, Object> claims = new java.util.HashMap<>();
        claims.put("authorities", authorities);
        claims.put("perm_epoch", user.getPermissionEpoch());
        claims.put("uid", user.getId());
        claims.putAll(AuthServiceImpl.securityClaims(user, evaluation));
        String access = jwtUtil.generateToken(user.getUsername(), ttlMs, "access", claims);
        auditLogService.record("AUTH_REFRESH", "USER", String.valueOf(user.getId()), "SUCCESS", null, user.getId(), user.getUsername(), null, null, ip, ua);
        return RefreshTokenResponse.builder()
                .accessToken(access)
                .refreshToken(next.getToken())
                .tokenType("Bearer")
                .expiresIn(ttlMs / 1000)
                .permissionsVersion(user.getPermissionEpoch())
                .securityState(AuthServiceImpl.toSecurityState(user, evaluation))
                .mustChangePassword(evaluation.rotationRequired())
                .build();
    }

    private RefreshToken issue(User user, String familyId, String replacedByIgnored) {
        String jti = UUID.randomUUID().toString();
        long ttlMs = refreshExpirationMs;
        String raw = jwtUtil.generateToken(user.getUsername(), ttlMs, "refresh", Map.of("jti", jti, "family", familyId, "uid", user.getId()));
        RefreshToken token = RefreshToken.builder().user(user).build();
        token.setToken(raw);
        token.setTokenJti(jti);
        token.setFamilyId(familyId);
        token.setTokenHash(hash(raw));
        token.setIssuedAt(Instant.now());
        token.setExpiryDate(Instant.now().plusMillis(ttlMs));
        token.setRevocationReason(null);
        token.setRevokedAt(null);
        token.setRotatedAt(null);
        return token;
    }

    private void revokeFamily(String familyId, String reason) {
        if (familyId == null) return;
        refreshTokenRepository.findByFamilyIdAndRevokedAtIsNull(familyId).forEach(t -> {
            t.setRevokedAt(Instant.now());
            t.setRevocationReason(reason);
            refreshTokenRepository.save(t);
        });
    }

    private String hash(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) return sra.getRequest();
        return null;
    }
}
