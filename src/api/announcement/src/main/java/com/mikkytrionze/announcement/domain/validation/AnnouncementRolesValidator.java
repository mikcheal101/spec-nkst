package com.mikkytrionze.announcement.domain.validation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Closed-set check for announcement role targeting.
 * Every entry must name a known role; unknown values fail fast with a
 * 400 through the existing {@code IllegalArgumentException} handler.
 * Accepted values are the {@code ERole} names plus the legacy
 * {@code ADMIN} grant and the generic {@code MEMBER} target, matched
 * case-insensitively with an optional {@code ROLE_} prefix (the same
 * canonical form as the audience filter). Assigned leadership titles
 * are free-form and stay outside this closed set.
 */
public final class AnnouncementRolesValidator {

    private static final Set<String> KNOWN_ROLES = Set.of(
            "SUPER_ADMIN",
            "CHURCH_ADMIN",
            "PASTOR",
            "ELDER",
            "DEACON",
            "TREASURER",
            "MEMBER_BAPTISED",
            "MEMBER_UNBAPTISED",
            "ADMIN",
            "MEMBER");

    private AnnouncementRolesValidator() {
    }

    /**
     * Validates role targeting and returns the canonical cleaned list.
     *
     * @param roles raw role entries, never null and never empty
     * @return canonical upper-case role names without any {@code ROLE_} prefix
     * @throws IllegalArgumentException on null or empty input, or when any
     *         entry is null, blank, or not a known role
     */
    public static List<String> validate(List<String> roles) {
        if (roles == null || roles.isEmpty()) {
            throw new IllegalArgumentException("At least one role must be allowed");
        }
        List<String> cleaned = new ArrayList<>(roles.size());
        for (String role : roles) {
            cleaned.add(cleaned(role));
        }
        return List.copyOf(cleaned);
    }

    private static String cleaned(String role) {
        if (role == null) {
            throw new IllegalArgumentException("rolesAllowed must not contain null roles");
        }
        String raw = role.trim();
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("rolesAllowed must not contain blank roles");
        }
        String canonical = canonical(raw);
        if (!KNOWN_ROLES.contains(canonical)) {
            throw new IllegalArgumentException("Unknown role: " + raw);
        }
        return canonical;
    }

    private static String canonical(String role) {
        String upper = role.toUpperCase(Locale.ROOT);
        return upper.startsWith("ROLE_") ? upper.substring(5) : upper;
    }
}
