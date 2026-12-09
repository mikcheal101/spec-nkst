package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;

import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** Canonical contact normalization, deleted-inclusive pre-checks, and conflict attribution. */
public class MemberCanonicalContactSupport {

    private final PhoneNumberNormalizer phoneNumberNormalizer;
    private final JdbcTemplate jdbcTemplate;

    public MemberCanonicalContactSupport(PhoneNumberNormalizer phoneNumberNormalizer,
            JdbcTemplate jdbcTemplate) {
        this.phoneNumberNormalizer = phoneNumberNormalizer;
        this.jdbcTemplate = jdbcTemplate;
    }

    String canonicalPhone(String raw) {
        if (raw == null) {
            return "";
        }
        try {
            return phoneNumberNormalizer.normalize(raw);
        } catch (IllegalArgumentException invalid) {
            throw new com.mikkytrionze.churchmanagement.shared.exception.BadRequestException(
                    "VALIDATION_ERROR");
        }
    }

    static String canonicalEmail(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    /** Deleted-inclusive existence check; DB uniques cover soft-deleted rows too. */
    boolean canonicalTakenByAnyone(String column, String value) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members WHERE " + column + " = ?",
                Integer.class, value);
        return count != null && count > 0;
    }

    /** Attributes an admin-create unique violation to the exact conflicting contact. */
    static ConflictException attributeCreateConflict(DataIntegrityViolationException duplicate,
            String canonicalTel, String canonicalEmail) {
        if ("email".equals(createConflictHint(duplicate))) {
            return new ConflictException("MEMBER_EMAIL_CONFLICT",
                    "A member with this canonical email address already exists");
        }
        return new ConflictException("MEMBER_PHONE_CONFLICT",
                "A member with this canonical phone number already exists");
    }

    /** Reads the fired constraint name from the database error text. */
    static String createConflictHint(DataIntegrityViolationException duplicate) {
        Throwable specific = duplicate.getMostSpecificCause();
        String raw = (specific != null ? String.valueOf(specific.getMessage())
                : String.valueOf(duplicate.getMessage())).toLowerCase(Locale.ROOT);
        if (raw.contains("canonical_tel")) {
            return "phone";
        }
        if (raw.contains("canonical_email")) {
            return "email";
        }
        if (raw.contains("email_address")) {
            return "email";
        }
        if (raw.contains("members(tel") || raw.contains("members (tel")
                || raw.contains("`tel`") || raw.contains("'tel'")) {
            return "phone";
        }
        return null;
    }
}
