package com.mikkytrionze.churchmanagement.member.domain.enums;

/**
 * Member classification tier. One member holds exactly one tier at one time.
 * Stored as a string in the database. Suspension and revocation are overlays
 * on the stored tier, never extra tier values.
 */
public enum MemberTier {
    GUEST,
    STANDARD_MEMBER,
    VERIFIED_COMMUNICANT
}
