package com.mikkytrionze.auth.user.application.service;

import org.springframework.stereotype.Service;

/**
 * Formatting-only phone canonicalization shared with {@code api-service}. The algorithm is
 * deliberately identical in both services (see the duplicated parity test) so a username
 * derived on one side always matches the other.
 */
@Service
public class PhoneNumberNormalizer {

    private static final String FORMATTING = "[ \\t\\u00A0\\-\\.\\(\\)\\[\\]]";

    public String normalize(String input) {
        if (input == null) {
            return "";
        }
        String stripped = input.trim().replaceAll(FORMATTING, "").replaceFirst("^\\+", "");
        if (stripped.isEmpty()) {
            return "";
        }
        for (int i = 0; i < stripped.length(); i++) {
            if (!Character.isDigit(stripped.charAt(i))) {
                throw new IllegalArgumentException("Phone number must contain digits and formatting only");
            }
        }
        return stripped;
    }
}
