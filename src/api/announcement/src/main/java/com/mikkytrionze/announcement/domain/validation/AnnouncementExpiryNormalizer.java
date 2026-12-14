package com.mikkytrionze.announcement.domain.validation;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;

/**
 * Normalizes announcement expiry timestamps to church operating zone wall time.
 *
 * <p>A zoneless value such as {@code 2026-12-23T01:31} is local time in the
 * church operating zone and is kept as-is. A zoned value keeps its exact
 * instant and is converted into the church zone before persistence as
 * {@link LocalDateTime}. Unparsable input fails closed with
 * {@link IllegalArgumentException}, which the shared exception handler maps to
 * {@code 400}.
 */
public final class AnnouncementExpiryNormalizer {

    /** Default church operating zone used when no per-church zone is supplied. */
    public static final ZoneId CHURCH_OPERATING_ZONE = ZoneId.of("Africa/Lagos");

    private AnnouncementExpiryNormalizer() {
    }

    public static LocalDateTime normalize(LocalDateTime expiresAt) {
        return normalize(expiresAt, CHURCH_OPERATING_ZONE);
    }

    public static LocalDateTime normalize(LocalDateTime expiresAt, ZoneId churchZone) {
        ZoneId zone = requireZone(churchZone);
        if (expiresAt == null) {
            throw new IllegalArgumentException("Expiration date is required");
        }
        return expiresAt.atZone(zone).toLocalDateTime();
    }

    public static LocalDateTime normalize(String rawExpiresAt) {
        return normalize(rawExpiresAt, CHURCH_OPERATING_ZONE);
    }

    public static LocalDateTime normalize(String rawExpiresAt, ZoneId churchZone) {
        ZoneId zone = requireZone(churchZone);
        if (rawExpiresAt == null || rawExpiresAt.isBlank()) {
            throw new IllegalArgumentException("Expiration date is required");
        }
        String value = rawExpiresAt.trim();
        LocalDateTime zoneless = parseZoneless(value);
        if (zoneless != null) {
            return zoneless.atZone(zone).toLocalDateTime();
        }
        OffsetDateTime offset = parseOffset(value);
        if (offset != null) {
            return offset.atZoneSameInstant(zone).toLocalDateTime();
        }
        ZonedDateTime zoned = parseZoned(value);
        if (zoned != null) {
            return zoned.withZoneSameInstant(zone).toLocalDateTime();
        }
        throw new IllegalArgumentException("Expiration date is not parsable");
    }

    private static ZoneId requireZone(ZoneId churchZone) {
        if (churchZone == null) {
            throw new IllegalArgumentException("Church operating zone is required");
        }
        return churchZone;
    }

    private static LocalDateTime parseZoneless(String value) {
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException notZoneless) {
            return null;
        }
    }

    private static OffsetDateTime parseOffset(String value) {
        try {
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException notOffset) {
            return null;
        }
    }

    private static ZonedDateTime parseZoned(String value) {
        try {
            return ZonedDateTime.parse(value);
        } catch (DateTimeParseException notZoned) {
            return null;
        }
    }
}
