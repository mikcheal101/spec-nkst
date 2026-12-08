package com.mikkytrionze.auth.user.api.response;

/**
 * T030 (019 US1) — Operation A2 success shape (auth-contract §4.3):
 * {@code rotationRequired: false} and {@code credentialState: ACTIVE}.
 */
public record RotationResponse(
        boolean rotationRequired,
        String credentialState
) {
}
