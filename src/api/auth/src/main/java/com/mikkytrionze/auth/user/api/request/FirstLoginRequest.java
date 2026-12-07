package com.mikkytrionze.auth.user.api.request;

/**
 * T030 (019 US1) — Operation A1 first-login body (auth-contract §3.2).
 *
 * <p>Deliberately free of Bean Validation annotations: blank or missing fields
 * must surface as {@code 422 VALIDATION_FAILED} with a violation list
 * (contract §3.4), while the shared validation handler renders {@code 400},
 * so the controller performs explicit blank checks instead.
 */
public record FirstLoginRequest(
        String username,
        String temporaryPassword
) {
}
