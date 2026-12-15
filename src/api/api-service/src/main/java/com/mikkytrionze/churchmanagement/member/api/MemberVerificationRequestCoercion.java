package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.shared.exception.BadRequestException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lenient request coercion for the verification surfaces.
 *
 * <p>Malformed identifiers coerce to null or fail as {@code 422}, never
 * {@code 400} or {@code 500}; unknown churches and submissions read as not
 * found so cross-church existence never leaks.
 */
public final class MemberVerificationRequestCoercion {

    private static final int MAX_ALIAS_INDEX = 1000;

    private MemberVerificationRequestCoercion() {
    }

    public static Long toLong(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Long.valueOf(text.trim());
            } catch (NumberFormatException notNumeric) {
                return null;
            }
        }
        return null;
    }

    public static String toText(Object raw) {
        if (raw instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    public static List<String> toTextList(Object raw) {
        if (raw instanceof List<?> list) {
            List<String> cleaned = new ArrayList<>();
            for (Object item : list) {
                if (item != null) {
                    cleaned.add(String.valueOf(item));
                }
            }
            return cleaned;
        }
        return null;
    }

    public static Long toChurchId(String raw) {
        try {
            return Long.valueOf(String.valueOf(raw).trim());
        } catch (NumberFormatException | NullPointerException notAChurch) {
            throw new ResourceNotFoundException("Church not found");
        }
    }

    public static Long toSubmissionId(String raw) {
        try {
            return Long.valueOf(String.valueOf(raw).trim());
        } catch (NumberFormatException | NullPointerException notASubmission) {
            throw new ResourceNotFoundException("Submission not found");
        }
    }

    /**
     * Parses a contract submission alias such as {@code sub_001} to its
     * 1-based position in the church queue, or null when not an alias.
     *
     * <p>Pure parsing only: the caller resolves the position against the
     * path church, so cross-church codes stay not found with zero leak.
     */
    public static Integer submissionAliasIndex(String raw) {
        if (raw == null) {
            return null;
        }
        String clean = raw.trim();
        if (!clean.regionMatches(true, 0, "sub_", 0, 4)) {
            return null;
        }
        try {
            int index = Integer.parseInt(clean.substring(4));
            if (index >= 1 && index <= MAX_ALIAS_INDEX) {
                return index;
            }
        } catch (NumberFormatException notAnAlias) {
            return null;
        }
        return null;
    }

    public static String toQueueState(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim();
        if (MemberVerificationStatus.PENDING_VERIFICATION.equals(norm)
                || MemberVerificationStatus.VERIFIED.equals(norm)
                || MemberVerificationStatus.REJECTED.equals(norm)) {
            return norm;
        }
        throw new BadRequestException("Invalid state filter");
    }

    /**
     * Parses a queue date bound and normalises it to the UTC instant it names.
     *
     * <p>ASD-STE100 M6: {@code OffsetDateTime.toLocalDateTime()} drops the
     * offset, so a bound such as {@code 12:00+05:00} filtered by the 12:00
     * wall time instead of the 07:00 UTC instant it names (an off-by-hours
     * window). Converting through the instant on a single UTC clock keeps the
     * accepted contract format identical while filtering by instant.
     */
    public static LocalDateTime toQueueBound(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw.trim()).toInstant()
                    .atOffset(ZoneOffset.UTC).toLocalDateTime();
        } catch (DateTimeParseException notDateTime) {
            throw new BadRequestException("Invalid " + name + " filter");
        }
    }

    public static int toQueuePage(String raw) {
        try {
            int page = Integer.parseInt(String.valueOf(raw).trim());
            if (page >= 1) {
                return page;
            }
        } catch (NumberFormatException notANumber) {
            // fall through to the contract 400 below
        }
        throw new BadRequestException("Invalid page");
    }

    public static int toQueueSize(String raw) {
        try {
            int size = Integer.parseInt(String.valueOf(raw).trim());
            if (size >= 1 && size <= 100) {
                return size;
            }
        } catch (NumberFormatException notANumber) {
            // fall through to the contract 400 below
        }
        throw new BadRequestException("Invalid size");
    }

    public static Integer toReviewVersion(Object raw) {
        if (raw instanceof Number number) {
            return number.intValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException notNumeric) {
                return null;
            }
        }
        return null;
    }

    public static Map<String, Object> toReviewPayload(Object raw) {
        if (!(raw instanceof Map<?, ?> source)) {
            return Map.of();
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            if (entry.getKey() != null) {
                payload.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return payload;
    }

    public static int toRevokeVersion(Object raw) {        if (raw instanceof Number number) {
            return number.intValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException notNumeric) {
                return -1;
            }
        }
        return -1;
    }

    public static String toRevokeReason(Object raw) {
        if (!(raw instanceof String text) || text.isBlank()) {
            return null;
        }
        String clean = text.trim();
        if (clean.length() < 10 || clean.length() > 500) {
            return null;
        }
        return clean;
    }
}
