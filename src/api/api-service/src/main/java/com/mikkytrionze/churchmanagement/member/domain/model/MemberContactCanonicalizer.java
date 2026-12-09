package com.mikkytrionze.churchmanagement.member.domain.model;

/**
 * Canonical contact derivation for {@link Member}.
 *
 * <p>Extracted from {@code Member} (T088 file-ceiling split): pure static
 * helpers with zero behavior change. The JPA lifecycle callback stays on the
 * entity and delegates here.
 */
final class MemberContactCanonicalizer {

    private MemberContactCanonicalizer() {
    }

    /**
     * Digit canonical form of a raw phone value. Returns null for blank
     * input or for values holding non-digit content beyond the formatting
     * characters (service validation owns malformed rejection with 422; a null
     * canonical simply never collides). Kept intentionally identical to {@code
     * PhoneNumberNormalizer#normalize}: if that component changes, this method
     * must change with it — the service compares its normalized input against
     * the stored canonical form.
     *
     * <p>T116 (FR-117) acceptance: tabs ({@code U+0009}) and non-breaking
     * spaces ({@code U+00A0}) are stripped here and must stay stripped — the
     * migration backfill cannot spell them portably, so any legacy row holding
     * them keeps a stale canonical until its next JPA update self-heals it.
     *
     * <p>Package-visible for tests.
     */
    static String canonicalizePhone(String raw) {
        if (raw == null) {
            return null;
        }
        String stripped = raw.trim()
                .replaceAll("[ \\t\\u00A0\\-\\.\\(\\)\\[\\]]", "")
                .replaceFirst("^\\+", "");
        if (stripped.isEmpty()) {
            return null;
        }
        for (int i = 0; i < stripped.length(); i++) {
            if (!Character.isDigit(stripped.charAt(i))) {
                return null;
            }
        }
        return stripped;
    }

    /**
     * Canonical form of a raw email value (trim plus lower-case),
     * mirroring the service normalizer. Null for blank input.
     *
     * <p>Package-visible for tests.
     */
    static String canonicalizeEmail(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
