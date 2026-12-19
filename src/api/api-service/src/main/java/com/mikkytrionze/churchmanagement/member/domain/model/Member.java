package com.mikkytrionze.churchmanagement.member.domain.model;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.enums.MemberTier;
import com.mikkytrionze.churchmanagement.shared.domain.Auditable;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.SQLRestriction;

import java.time.Instant;

@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "members", uniqueConstraints = {
        @UniqueConstraint(name = "uq_members_canonical_tel", columnNames = "canonical_tel"),
        @UniqueConstraint(name = "uq_members_canonical_email", columnNames = "canonical_email")
})
@SuperBuilder(toBuilder = true)
@SQLRestriction("deleted = false")
public class Member extends Auditable {

    @Column(unique = true, nullable = false)
    private String tel;

    @Column(nullable = false)
    private String lastName;

    @Column(nullable = false)
    private String firstName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private Gender gender = Gender.MALE;

    @Column(name = "middle_name")
    private String middleName;

    @Column(unique = true, name = "email_address")
    private String emailAddress;

    /**
     * T097 (019-member-mobile-onboarding): canonical contact columns backing
     * the FR-117/FR-118 global uniqueness guarantee at the database level.
     *
     * <p>{@code canonicalTel} is the digit canonical form of {@code tel}
     * (spaces, dashes, dots, brackets, parentheses and a leading plus are
     * formatting only, mirroring {@code PhoneNumberNormalizer}); {@code
     * canonicalEmail} is the trimmed lower-cased form of {@code emailAddress}.
     * Both carry database unique constraints ({@code uq_members_canonical_tel},
     * {@code uq_members_canonical_email}, see migration
     * {@code 003-member-onboarding} and the matching {@code @Table}
     * declaration above) so canonically equal but literally different values
     * (for example {@code +234...} versus {@code 234 ...} with dashes) cannot
     * both commit, even when two requests pass the application pre-check
     * concurrently. The literal {@code tel}/{@code email_address} uniques stay
     * as a second backstop.
     *
     * <p>Both columns are nullable: email is optional, and a null canonical
     * marks a value the canonicalizer refused (blank or, for phone, holding
     * non-digit content beyond formatting, which service validation rejects
     * before persist). Nulls never collide under unique constraints, so legacy
     * or natively inserted rows without canonical values cannot false-positive;
     * the migration backfills existing rows and every JPA write repopulates
     * through {@link #populateCanonicalContact()}.
     */
    @Column(name = "canonical_tel", length = 50)
    private String canonicalTel;

    @Column(name = "canonical_email", length = 500)
    private String canonicalEmail;

    /**
     * T097: populates the canonical contact columns on every JPA write path
     * (persist and update), so provisioning, draft saves, submits, and test
     * seeding all carry database-enforced canonical uniqueness without every
     * caller repeating the derivation. Native bulk inserts bypass this
     * callback and leave nulls, which never collide; they are covered by the
     * migration backfill, not by this hook.
     */
    @PrePersist
    @PreUpdate
    private void populateCanonicalContact() {
        this.canonicalTel = MemberContactCanonicalizer.canonicalizePhone(this.tel);
        this.canonicalEmail = MemberContactCanonicalizer.canonicalizeEmail(this.emailAddress);
    }

    /** Delegates to {@link MemberContactCanonicalizer}; kept for compatibility. */
    static String canonicalizePhone(String raw) {
        return MemberContactCanonicalizer.canonicalizePhone(raw);
    }

    /** Delegates to {@link MemberContactCanonicalizer}; kept for compatibility. */
    static String canonicalizeEmail(String raw) {
        return MemberContactCanonicalizer.canonicalizeEmail(raw);
    }

    @Builder.Default
    private boolean isBaptised = false;

    @Builder.Default
    @Column(name = "is_admin")
    private boolean isAdmin = false;

    /**
     * Classification tier. Stored as a string. Defaults to GUEST so legacy
     * rows and fresh invites never widen access.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "tier", nullable = false, length = 32)
    @Builder.Default
    private MemberTier tier = MemberTier.GUEST;

    /**
     * Optimistic-locking version. Starts at 0. Every transition requires the
     * caller-supplied expected version to match and then increments by one.
     * A mismatch rejects with 409 TIER_VERSION_CONFLICT and writes no audit.
     */
    @Column(name = "tier_version", nullable = false)
    @Builder.Default
    private Long tierVersion = 0L;

    /**
     * Suspension overlay. The stored tier is kept. A suspended member reads
     * as Guest-level access until lift.
     */
    @Column(name = "suspended", nullable = false)
    @Builder.Default
    private boolean suspended = false;

    @Column(name = "suspended_at")
    private Instant suspendedAt;

    @Column(name = "suspended_by")
    private Long suspendedBy;

    /**
     * Revocation overlay. The stored tier is kept. A revoked member loses
     * all access including audience ALL until reinstatement or re-invite.
     */
    @Column(name = "revoked", nullable = false)
    @Builder.Default
    private boolean revoked = false;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_by")
    private Long revokedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "church_id", nullable = false)
    private Church church;

    @OneToOne(cascade = CascadeType.ALL)
    @JoinColumn(name = "baptism_record_id", referencedColumnName = "id")
    private BaptismRecord baptismRecord;

    @Column(unique = true)
    private Long userId;

    private String userType;

    private String address;
}
