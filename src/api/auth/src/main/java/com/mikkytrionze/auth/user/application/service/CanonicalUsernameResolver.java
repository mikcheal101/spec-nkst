package com.mikkytrionze.auth.user.application.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * One canonical username rule shared by provisioning, relinking and sign-in: phone numbers
 * use the shared formatting-only normalizer, everything else is trimmed and lower-cased.
 */
@Component
@RequiredArgsConstructor
public class CanonicalUsernameResolver {

    private final PhoneNumberNormalizer phoneNumberNormalizer;

    public String resolve(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        try {
            String normalized = phoneNumberNormalizer.normalize(trimmed);
            if (!normalized.isBlank()) return normalized;
        } catch (IllegalArgumentException ignored) {
            // Email/legacy username.
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }
}
