package com.mikkytrionze.auth.user.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class RefreshTokenResponse {
    private String accessToken;
    private String refreshToken;
    private String tokenType;
    private long expiresIn;
    private long permissionsVersion;

    /** Re-derived from the database on every refresh; a refresh never clears a gate. */
    private SecurityState securityState;
    /** Legacy-friendly mirror of {@code securityState.mustChangePassword}.
     * T099 (019 residual; auth-contract additive-only §1) — permanent additive mirror,
     * retained (not removed) for the same reasons as SignInResponse.mustChangePassword:
     * removal would be contract-breaking for pre-019/old clients, so it stays; the
     * authoritative gate stays securityState re-derived from the database on every
     * refresh (a refresh never clears a gate). */
    private Boolean mustChangePassword;
}
