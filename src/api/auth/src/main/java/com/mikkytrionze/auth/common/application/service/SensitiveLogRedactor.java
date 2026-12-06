package com.mikkytrionze.auth.common.application.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Redacts sensitive identifiers before they reach log lines (HYG-US3-LEAK-006 through
 * HYG-US3-LEAK-008). A truncated SHA-256 hex keeps correlation (equal inputs produce
 * equal hashes) while revealing nothing about the input. The truncation length keeps
 * enough entropy for same-run correlation without inviting offline reversal of
 * low-entropy inputs; identifiers logged this way must still never be bearer secrets.
 */
public final class SensitiveLogRedactor {

    /** Hex characters kept from the digest. Long enough to correlate, too short to reverse. */
    private static final int TRUNCATED_HASH_CHARS = 12;

    private SensitiveLogRedactor() {
    }

    public static String truncatedHash(String value) {
        if (value == null || value.isEmpty()) {
            return "absent";
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.substring(0, Math.min(TRUNCATED_HASH_CHARS, hex.length()));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
