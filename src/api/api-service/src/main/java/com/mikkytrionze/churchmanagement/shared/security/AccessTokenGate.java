package com.mikkytrionze.churchmanagement.shared.security;

import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Single admission rule for bearer access tokens, shared by the HTTP edge
 * ({@link JwtAuthFilter}) and the internal gRPC edge ({@code GrpcChurchService}) so both
 * paths deny exactly the same tokens: a blacklisted {@code jti}, a non-access token type
 * (refresh tokens carry {@code uid} but no security state), a present-but-unusable
 * {@code uid} or {@code perm_epoch}, a stale permission epoch, or a security state that is
 * absent, malformed, expired, rotation-blocked, or onboarding-incomplete.
 *
 * <p>Every check is fail-closed and none mutates state. A missing {@code perm_epoch} stays
 * tolerated for legacy tokens; a claim that is present but unparseable is stale, mirroring
 * the {@code uid} rule.</p>
 */
@Component
public class AccessTokenGate {

    public static final String TYPE_CLAIM = "type";
    public static final String ACCESS_TYPE = "access";
    public static final String PERMISSION_EPOCH_CLAIM = "perm_epoch";

    /** The first failed gate for a token; callers map it to their own transport error. */
    public enum Denial {
        REVOKED, STALE, NOT_ELIGIBLE, ROTATION_REQUIRED, SECURITY_STATE_REQUIRED
    }

    private final TokenRevocationService revocationService;
    private final SecurityStateReader securityStateReader;

    public AccessTokenGate(TokenRevocationService revocationService,
            SecurityStateReader securityStateReader) {
        this.revocationService = revocationService;
        this.securityStateReader = securityStateReader;
    }

    /** Returns the first denial, or {@code null} when the token passes every gate. */
    public Denial evaluate(Map<String, Object> claims, String jti) {
        if (revocationService.isBlacklisted(jti)) return Denial.REVOKED;
        if (claims == null || !ACCESS_TYPE.equals(claims.get(TYPE_CLAIM))) return Denial.STALE;

        Long uid = IdentityResolver.parseUid(claims.get(IdentityResolver.UID_CLAIM));
        if (IdentityResolver.hasUidClaim(claims) && uid == null) return Denial.STALE;

        Long epoch = null;
        if (claims.containsKey(PERMISSION_EPOCH_CLAIM)) {
            epoch = IdentityResolver.parseIntegral(claims.get(PERMISSION_EPOCH_CLAIM));
            if (epoch == null) return Denial.STALE;
        }
        if (revocationService.isEpochStale(uid, epoch)) return Denial.STALE;

        SecurityStateReader.ReadResult read = securityStateReader.read(claims);
        if (!read.isValid()) return Denial.STALE;
        SecurityStateReader.SecurityState state = read.state();
        if ("EXPIRED".equals(state.credentialState())) return Denial.NOT_ELIGIBLE;
        if (state.mustChangePassword() || "TEMPORARY".equals(state.credentialState())) {
            return Denial.ROTATION_REQUIRED;
        }
        if (state.onboardingRequired()
                || !state.onboardingMissing().isEmpty()
                || !"ACTIVE".equals(state.credentialState())) {
            return Denial.SECURITY_STATE_REQUIRED;
        }
        return null;
    }
}
