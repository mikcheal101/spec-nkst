package com.mikkytrionze.auth.user.api.response;

import java.time.Instant;

public record InternalProvisionResponse(
        Long userId,
        String username,
        String temporaryPassword,
        Instant expiresAt,
        String credentialStatus,
        boolean replayed
) {
}
