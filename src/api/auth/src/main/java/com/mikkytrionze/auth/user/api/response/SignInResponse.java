package com.mikkytrionze.auth.user.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class SignInResponse {
    private String accessToken;
    private String refreshToken;
    private String tokenType;
    private long expiresIn;
    private long permissionsVersion;

    /** Additive credential/onboarding state; authoritative gate for every protected route. */
    private SecurityState securityState;
    /** Legacy-friendly mirror of {@code securityState.mustChangePassword}.
     * T099 (019 residual; auth-contract additive-only §1) — permanent additive mirror,
     * retained (not removed). Mobile-impact check: the 019 mobile rotation guard reads
     * {@code securityState.mustChangePassword}, while pre-019/old clients read this
     * top-level mirror; RotationGateFilterIT and the SignInResponse OpenAPI schema both
     * pin it. Removal would be contract-breaking, so the mirror stays permanently;
     * the authoritative gate stays securityState plus rotationRequired plus the
     * filter-level 403 ROTATION_REQUIRED — this field is convenience only. */
    private Boolean mustChangePassword;
    /**
     * T031 (019 US1; auth-contract §5.3) — additive A3 success field.
     * Full sessions carry {@code false}; gated sign-ins carry {@code true}
     * (the authoritative {@code 403 ROTATION_REQUIRED} gate stays enforced
     * by the filters on every protected route, not at sign-in).
     */
    private Boolean rotationRequired;

    // backward compatibility
    public String getToken() { return accessToken; }
    public void setToken(String token) { this.accessToken = token; }
}
