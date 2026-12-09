package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.domain.model.Priority;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * T032 - eligibility-flag query filters: Standard Member access to
 * targeted items requires eligibleStandard true.
 */
class TierAudienceFilterTest {

    private final TierAudienceFilter filter = new TierAudienceFilter();

    private Announcement item(Audience audience, boolean eligible) {
        return Announcement.builder()
                .id(1L)
                .churchId(1L)
                .churchName("C1")
                .title("T")
                .content("c")
                .priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(audience)
                .eligibleStandard(eligible)
                .deleted(false)
                .build();
    }

    @Test
    void guestSeesOnlyAll() {
        TierContext guest = new TierContext(MemberTier.GUEST, false, false);

        assertThat(filter.isVisible(item(Audience.ALL, false), guest)).isTrue();
        assertThat(filter.isVisible(item(Audience.TARGETED, true), guest)).isFalse();
        assertThat(filter.isVisible(item(Audience.COMMUNICANT_ONLY, true), guest)).isFalse();
    }

    @Test
    void standardNeedsEligibleStandardForTargeted() {
        TierContext standard = new TierContext(MemberTier.STANDARD_MEMBER, false, false);

        assertThat(filter.isVisible(item(Audience.ALL, false), standard)).isTrue();
        assertThat(filter.isVisible(item(Audience.TARGETED, true), standard)).isTrue();
        assertThat(filter.isVisible(item(Audience.TARGETED, false), standard)).isFalse();
        assertThat(filter.isVisible(item(Audience.COMMUNICANT_ONLY, true), standard)).isFalse();
    }

    @Test
    void verifiedSeesEligibleTargetedAndCommunicantOnly() {
        TierContext verified = new TierContext(MemberTier.VERIFIED_COMMUNICANT, false, false);

        assertThat(filter.isVisible(item(Audience.ALL, false), verified)).isTrue();
        assertThat(filter.isVisible(item(Audience.TARGETED, true), verified)).isTrue();
        assertThat(filter.isVisible(item(Audience.TARGETED, false), verified)).isFalse();
        assertThat(filter.isVisible(item(Audience.COMMUNICANT_ONLY, true), verified)).isTrue();
    }

    @Test
    void suspendedFallsBackToGuestLevel() {
        TierContext suspended = new TierContext(MemberTier.VERIFIED_COMMUNICANT, true, false);

        assertThat(filter.isVisible(item(Audience.ALL, false), suspended)).isTrue();
        assertThat(filter.isVisible(item(Audience.TARGETED, true), suspended)).isFalse();
        assertThat(filter.isVisible(item(Audience.COMMUNICANT_ONLY, true), suspended)).isFalse();
    }

    @Test
    void revokedSeesNothing() {
        TierContext revoked = new TierContext(MemberTier.VERIFIED_COMMUNICANT, false, true);

        assertThat(filter.isVisible(item(Audience.ALL, false), revoked)).isFalse();
        assertThat(filter.includeTargeted(revoked)).isFalse();
        assertThat(filter.includeCommunicant(revoked)).isFalse();
    }

    @Test
    void nullInputsDenyClosed() {
        TierContext standard = new TierContext(MemberTier.STANDARD_MEMBER, false, false);

        assertThat(filter.isVisible(null, standard)).isFalse();
        assertThat(filter.isVisible(item(Audience.ALL, false), null)).isFalse();
    }

    @Test
    void includeFlagsMatchMatrix() {
        TierContext guest = new TierContext(MemberTier.GUEST, false, false);
        TierContext standard = new TierContext(MemberTier.STANDARD_MEMBER, false, false);
        TierContext verified = new TierContext(MemberTier.VERIFIED_COMMUNICANT, false, false);

        assertThat(filter.includeTargeted(guest)).isFalse();
        assertThat(filter.includeCommunicant(guest)).isFalse();
        assertThat(filter.includeTargeted(standard)).isTrue();
        assertThat(filter.includeCommunicant(standard)).isFalse();
        assertThat(filter.includeTargeted(verified)).isTrue();
        assertThat(filter.includeCommunicant(verified)).isTrue();
    }
}
