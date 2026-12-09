package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Closes the {@code includeTargeted}/{@code includeCommunicant} branches: null
 * contexts deny closed, and suspended callers stay at Guest level even when the
 * stored tier is privileged.
 */
class TierAudienceFilterIncludeBranchesTest {

    private final TierAudienceFilter filter = new TierAudienceFilter();

    @Test
    void nullContextDeniesClosed() {
        assertThat(filter.includeTargeted(null)).isFalse();
        assertThat(filter.includeCommunicant(null)).isFalse();
    }

    @Test
    void suspendedStandardMemberLosesTargetedAccess() {
        TierContext suspended = new TierContext(MemberTier.STANDARD_MEMBER, true, false);

        assertThat(filter.includeTargeted(suspended)).isFalse();
        assertThat(filter.includeCommunicant(suspended)).isFalse();
    }

    @Test
    void suspendedVerifiedCommunicantLosesCommunicantAccess() {
        TierContext suspended = new TierContext(MemberTier.VERIFIED_COMMUNICANT, true, false);

        assertThat(filter.includeTargeted(suspended)).isFalse();
        assertThat(filter.includeCommunicant(suspended)).isFalse();
    }

    @Test
    void guestHasNoIncludes() {
        TierContext guest = new TierContext(MemberTier.GUEST, false, false);

        assertThat(filter.includeTargeted(guest)).isFalse();
        assertThat(filter.includeCommunicant(guest)).isFalse();
    }

    @Test
    void standardMemberIncludesTargetedOnly() {
        TierContext standard = new TierContext(MemberTier.STANDARD_MEMBER, false, false);

        assertThat(filter.includeTargeted(standard)).isTrue();
        assertThat(filter.includeCommunicant(standard)).isFalse();
    }

    @Test
    void verifiedCommunicantIncludesBoth() {
        TierContext verified = new TierContext(MemberTier.VERIFIED_COMMUNICANT, false, false);

        assertThat(filter.includeTargeted(verified)).isTrue();
        assertThat(filter.includeCommunicant(verified)).isTrue();
    }
}
