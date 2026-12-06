package com.mikkytrionze.auth.user.api.response;

/**
 * Typed form of the {@code POST /api/v1/auth/step-up} response body (HYG-CONV-011).
 * The JSON shape is identical to the previous {@code Map.of("stepUpToken", token,
 * "expiresIn", ttl)}: same keys, same value types.
 */
public record StepUpResponse(String stepUpToken, long expiresIn) {
}
