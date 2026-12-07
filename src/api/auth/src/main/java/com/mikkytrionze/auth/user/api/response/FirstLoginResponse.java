package com.mikkytrionze.auth.user.api.response;

/**
 * T030 (019 US1) — Operation A1 success shape (auth-contract §3.3): a limited
 * session token pair plus {@code rotationRequired: true} and
 * {@code credentialState: TEMPORARY}. No profile data is included.
 */
public record FirstLoginResponse(
        String accessToken,
        String refreshToken,
        boolean rotationRequired,
        String credentialState
) {
}
