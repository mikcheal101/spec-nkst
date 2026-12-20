package com.mikkytrionze.churchmanagement.member;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Deterministic test data builders for the member roles and contribution
 * scenarios of US1 (member app) and US2 (member gives and gets a receipt).
 *
 * <p>Every value is synthetic and derived from the member id, so repeated
 * runs produce identical rows and two seeds never collide on the member
 * phone, email, or profile idempotency unique constraints.
 */
public final class MemberTestData {

    public static final long CHURCH_ID = 1L;
    public static final long OTHER_CHURCH_ID = 2L;
    public static final long MEMBER_ID = 1001L;
    public static final long OTHER_MEMBER_ID = 2001L;
    public static final long USER_ID = 9001L;
    public static final long OTHER_USER_ID = 9002L;

    private static final LocalDate BAPTISM_DATE = LocalDate.of(2020, 4, 12);
    private static final LocalDate COMMUNICANT_DATE = LocalDate.of(2021, 6, 6);
    private static final LocalDateTime EFFECTIVE_AT = LocalDateTime.of(2026, 1, 15, 9, 0);
    private static final long PHONE_BASE = 800_000_0000L;

    private MemberTestData() {
    }

    /** Standard Member: eligible to give, profile submitted, awaiting approval. */
    public static Builder standardMember() {
        return member(MemberTier.STANDARD_MEMBER)
                .profileComplete(true)
                .verificationStatus(MemberVerificationStatus.PENDING_VERIFICATION);
    }

    /** Verified Communicant: full member access, including contribution receipts. */
    public static Builder verifiedCommunicant() {
        return member(MemberTier.VERIFIED_COMMUNICANT)
                .profileComplete(true)
                .verificationStatus(MemberVerificationStatus.VERIFIED);
    }

    /** Guest: lowest tier, no contribution access, bootstrap verification state. */
    public static Builder guest() {
        return member(MemberTier.GUEST)
                .draftProfile()
                .verificationStatus(MemberVerificationStatus.ONBOARDING_INCOMPLETE);
    }

    /**
     * Onboarding-incomplete member: the tier claims Standard Member but the
     * profile and verification rows never completed. Contribution gates must
     * fail closed on the status, not trust the tier.
     */
    public static Builder onboardingIncomplete() {
        return member(MemberTier.STANDARD_MEMBER)
                .draftProfile()
                .verificationStatus(MemberVerificationStatus.ONBOARDING_INCOMPLETE);
    }

    /**
     * Member of another church: fully privileged (Verified Communicant,
     * verified status, complete profile) but homed in {@link #OTHER_CHURCH_ID}.
     * A denial against this member proves tenant or ownership scope, not a
     * tier or status gate.
     */
    public static Builder memberOfAnotherChurch() {
        return verifiedCommunicant()
                .id(OTHER_MEMBER_ID)
                .userId(OTHER_USER_ID)
                .church(OTHER_CHURCH_ID);
    }

    /** Base builder for one tier in the caller church. */
    public static Builder member(MemberTier tier) {
        return new Builder().tier(tier);
    }

    /** Church stub for scope tests; the gates read the id. */
    public static Church church(long id) {
        return Church.builder()
                .id(id)
                .name("Test Church " + id)
                .address(id + " Test Way")
                .status("ACTIVE")
                .churchType("PARENT")
                .build();
    }

    /** Fluent builder for one member plus its profile and verification rows. */
    public static final class Builder {

        private Long id = MEMBER_ID;
        private Long userId = USER_ID;
        private Long churchId = CHURCH_ID;
        private MemberTier tier = MemberTier.GUEST;
        private String verificationStatus = MemberVerificationStatus.ONBOARDING_INCOMPLETE;
        private boolean profileComplete;
        private boolean draftProfile;

        private Builder() {
        }

        public Builder id(long value) {
            this.id = value;
            return this;
        }

        public Builder userId(long value) {
            this.userId = value;
            return this;
        }

        public Builder church(long value) {
            this.churchId = value;
            return this;
        }

        public Builder tier(MemberTier value) {
            this.tier = value;
            return this;
        }

        public Builder verificationStatus(String value) {
            this.verificationStatus = value;
            return this;
        }

        public Builder profileComplete(boolean value) {
            this.profileComplete = value;
            this.draftProfile = !value;
            return this;
        }

        public Builder draftProfile() {
            this.profileComplete = false;
            this.draftProfile = true;
            return this;
        }

        public Seed build() {
            Member member = Member.builder()
                    .id(id)
                    .userId(userId)
                    .tel("+234" + (PHONE_BASE + id))
                    .emailAddress("member." + id + "@example.test")
                    .firstName("Test")
                    .lastName("Member" + id)
                    .gender(Gender.MALE)
                    .church(MemberTestData.church(churchId))
                    .tier(tier)
                    .tierVersion(0L)
                    .build();
            return new Seed(member, profile(), verification());
        }

        private MemberProfile profile() {
            var builder = MemberProfile.builder()
                    .memberId(id)
                    .churchId(churchId)
                    .street(draftProfile ? null : "1 Test Way")
                    .city(draftProfile ? null : "Test City")
                    .country(draftProfile ? null : "NG")
                    .completionFlag(profileComplete)
                    .idempotencyKey("member-test-data-" + id);
            if (profileComplete) {
                builder.baptismStatus(MemberProfile.BaptismStatus.BAPTIZED)
                        .baptismDate(BAPTISM_DATE)
                        .baptismPlace("Test Church " + churchId)
                        .communicantStatus(MemberProfile.CommunicantStatus.COMMUNICANT)
                        .communicantDate(COMMUNICANT_DATE)
                        .communicantPlace("Test Church " + churchId);
            }
            return builder.build();
        }

        private MemberVerificationStatus verification() {
            return MemberVerificationStatus.builder()
                    .memberId(id)
                    .status(verificationStatus)
                    .effectiveAt(EFFECTIVE_AT)
                    .actorId(userId)
                    .build();
        }
    }

    /** One member with the profile and verification rows that drive its role. */
    public record Seed(Member member, MemberProfile profile,
            MemberVerificationStatus verificationStatus) {
    }
}
