package com.mikkytrionze.churchmanagement.shared.util;

import org.springframework.stereotype.Component;

/**
 * Formatting-only phone canonicalization. Kept intentionally identical to the auth service
 * implementation so a username derived on either side always matches.
 */
@Component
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
