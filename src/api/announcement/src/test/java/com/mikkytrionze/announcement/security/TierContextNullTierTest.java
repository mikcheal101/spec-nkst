package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Covers the {@link TierContext} compact constructor: a null tier fails closed
 * to {@link MemberTier#GUEST} while explicit tiers are preserved.
 */
class TierContextNullTierTest {

    @Test
    void nullTierFailsClosedToGuest() {
        TierContext context = new TierContext(null, false, false);

        assertThat(context.tier()).isEqualTo(MemberTier.GUEST);
        assertThat(context.suspended()).isFalse();
        assertThat(context.revoked()).isFalse();
    }

    @Test
    void explicitTierIsPreserved() {
        TierContext context = new TierContext(MemberTier.VERIFIED_COMMUNICANT, true, true);

        assertThat(context.tier()).isEqualTo(MemberTier.VERIFIED_COMMUNICANT);
        assertThat(context.suspended()).isTrue();
        assertThat(context.revoked()).isTrue();
    }
}
