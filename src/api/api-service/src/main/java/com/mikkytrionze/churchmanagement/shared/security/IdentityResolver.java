package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;

import java.util.Map;
import java.util.Optional;

/**
 * Single identity-resolution rule shared by the HTTP ({@link SecurityUtils}) and gRPC
 * ({@code GrpcChurchService}) paths.
 *
 * <p>The verified {@code uid} claim is immutable account identity and always wins over the
 * mutable login identifier (tel/email), which a member can change through self-service. A
 * token that carries a uid never falls back to the identifier: when the uid has no member
 * row, or the claim is unusable, resolution fails closed. A stale identifier later claimed
 * by another member must never select that other member's row. Identifier resolution
 * remains only for uid-less legacy tokens.</p>
 */
public final class IdentityResolver {

    public static final String UID_CLAIM = "uid";

    private IdentityResolver() {
    }

    /** True when the claims/details carry a uid key at all, usable or not. */
    public static boolean hasUidClaim(Object claims) {
        return claims instanceof Map<?, ?> map && map.containsKey(UID_CLAIM);
    }

    /** Parses the uid claim from a claims/details map; null when absent or unusable. */
    public static Long uidFrom(Object claims) {
        if (!(claims instanceof Map<?, ?> map)) return null;
        return parseUid(map.get(UID_CLAIM));
    }

    /** Accepts an integral {@link Number} or a numeric string; anything else is unusable (null). */
    public static Long parseUid(Object raw) {
        return parseIntegral(raw);
    }

    /**
     * Parses an integral claim value exactly: a {@link Number} must be integral and fit in a
     * {@code long} (42.9 and overflowing values are rejected, never truncated), and a string
     * must be a plain decimal long. Anything else is unusable (null).
     */
    public static Long parseIntegral(Object raw) {
        if (raw instanceof Number number) {
            if (number instanceof Long || number instanceof Integer
                    || number instanceof Short || number instanceof Byte) {
                return number.longValue();
            }
            try {
                return new java.math.BigDecimal(number.toString()).longValueExact();
            } catch (NumberFormatException | ArithmeticException unusable) {
                return null;
            }
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Long.valueOf(text.trim());
            } catch (NumberFormatException malformed) {
                return null;
            }
        }
        return null;
    }

    /**
     * Resolves the member for a verified principal. A usable uid resolves by user id and
     * never falls through to the identifier; a present-but-unusable uid fails closed;
     * only a token with no uid claim may resolve by the mutable identifier.
     */
    public static Optional<Member> resolve(MemberRepository memberRepository, Object claims,
            String identifier) {
        Long uid = uidFrom(claims);
        if (uid != null) return memberRepository.findByUserId(uid);
        if (hasUidClaim(claims)) return Optional.empty();
        return identifier == null ? Optional.empty() : memberRepository.findByIdentifier(identifier);
    }
}
