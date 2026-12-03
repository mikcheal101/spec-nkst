package com.mikkytrionze.churchmanagement.member.api.response;

import java.time.Instant;

/** The plaintext exists only in the single create response. */
public record OneTimeCredential(String username, String temporaryPassword, Instant expiresAt) {

    @Override
    public String toString() {
        return "OneTimeCredential[username=" + username + ", expiresAt=" + expiresAt + "]";
    }
}
