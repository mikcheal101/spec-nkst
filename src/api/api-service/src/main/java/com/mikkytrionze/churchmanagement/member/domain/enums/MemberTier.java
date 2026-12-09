package com.mikkytrionze.churchmanagement.member.domain.enums;

/**
 * Member classification tier. One member holds exactly one tier at one time.
 * Stored as a string in the database. Suspension and revocation are overlays
 * on the stored tier, never extra tier values.
 *
 * <p>Tier ordering is defined by the explicit {@link #rank()} value, never by
 * declaration order or {@link Enum#ordinal()}. Reordering the constants must
 * not change authorization behavior.
 */
public enum MemberTier {
    GUEST(0),
    STANDARD_MEMBER(1),
    VERIFIED_COMMUNICANT(2);

    private final int rank;

    MemberTier(int rank) {
        this.rank = rank;
    }

    /** Explicit privilege rank; higher tiers carry higher ranks. */
    public int rank() {
        return rank;
    }
}
