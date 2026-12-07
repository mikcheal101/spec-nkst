package com.mikkytrionze.churchmanagement.member.domain.model;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.shared.domain.Auditable;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.SQLRestriction;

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
        this.canonicalTel = canonicalizePhone(this.tel);
        this.canonicalEmail = canonicalizeEmail(this.emailAddress);
    }

    /**
     * T097: digit canonical form of a raw phone value. Returns null for blank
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
     * T097: canonical form of a raw email value (trim plus lower-case),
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

    @Builder.Default
    private boolean isBaptised = false;

    @Builder.Default
    @Column(name = "is_admin")
    private boolean isAdmin = false;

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
