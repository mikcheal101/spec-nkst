package com.mikkytrionze.churchmanagement.member.application.validation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Pure phone-first contact rules for member create and update.
 * Phone is required: 7 to 15 digits with one optional leading plus.
 * Spaces, dashes, and parentheses are formatting only. Letters always fail.
 * Email is optional: blank input normalizes to null and skips format checks.
 */
public final class MemberContactValidator {

    private static final Pattern SEPARATORS = Pattern.compile("[\\s\\-()]");

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private MemberContactValidator() {
    }

    public static boolean isValidPhone(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String stripped = SEPARATORS.matcher(value).replaceAll("");
        if (stripped.isEmpty()) {
            return false;
        }
        String digits = stripped.startsWith("+") ? stripped.substring(1) : stripped;
        if (digits.contains("+")) {
            return false;
        }
        return digits.matches("\\d{7,15}");
    }

    public static String normalizeEmailToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static boolean isValidEmail(String value) {
        String normalized = normalizeEmailToNull(value);
        if (normalized == null) {
            return true;
        }
        return EMAIL.matcher(normalized).matches();
    }

    /** Field errors for a create payload. Empty means the contact passes. */
    public static Map<String, String> validateForCreate(String tel, String email) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (!isValidPhone(tel)) {
            errors.put("tel", blank(tel) ? "MEMBER_PHONE_REQUIRED" : "MEMBER_PHONE_INVALID");
        }
        if (!isValidEmail(email)) {
            errors.put("emailAddress", "MEMBER_EMAIL_INVALID");
        }
        return errors;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    /** 422-mapped contact failure. Handled by the member controller advice. */
    public static final class ValidationException extends RuntimeException {

        private final Map<String, String> fieldErrors;

        public ValidationException(Map<String, String> fieldErrors) {
            super("Member contact validation failed");
            this.fieldErrors = Map.copyOf(fieldErrors);
        }

        public Map<String, String> getFieldErrors() {
            return fieldErrors;
        }
    }
}
