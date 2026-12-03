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

    /** The one-time plaintext must never reach a log line. */
    @Override
    public String toString() {
        return "InternalProvisionResponse[userId=" + userId + ", username=" + username
                + ", expiresAt=" + expiresAt + ", credentialStatus=" + credentialStatus
                + ", replayed=" + replayed + "]";
    }
}
