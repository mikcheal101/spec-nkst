package com.mikkytrionze.churchmanagement.member.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * T042 (019-member-mobile-onboarding): current verification state of one member.
 *
 * <p>Maps the {@code member_verification_status} table created by migration
 * {@code 003-member-onboarding}. The primary key is the owner {@code member_id}
 * (no surrogate {@code id} column exists), so this entity deliberately does not
 * extend {@link com.mikkytrionze.churchmanagement.shared.domain.Auditable}.
 *
 * <p>Status values are exactly {@code onboarding_incomplete},
 * {@code pending_verification}, {@code verified} and {@code rejected}; they are
 * stored as plain strings so the persisted vocabulary always matches the
 * migration default and the profile/verification contracts. A missing row is
 * equivalent to {@code onboarding_incomplete} (bootstrap state before any
 * submit). Rejection reasons and correction steps are free-text columns owned
 * by the T052 verification service; T042 only reads {@code status} and writes
 * the deterministic {@code onboarding_incomplete}/{@code rejected} to
 * {@code pending_verification} move on a complete and valid P4 submit.
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Table(name = "member_verification_status")
public class MemberVerificationStatus {

    public static final String ONBOARDING_INCOMPLETE = "onboarding_incomplete";
    public static final String PENDING_VERIFICATION = "pending_verification";
    public static final String VERIFIED = "verified";
    public static final String REJECTED = "rejected";

    @Id
    @Column(name = "member_id")
    private Long memberId;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "effective_at", nullable = false)
    private LocalDateTime effectiveAt;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "rejection_reasons", columnDefinition = "TEXT")
    private String rejectionReasons;

    @Column(name = "correction_steps", columnDefinition = "TEXT")
    private String correctionSteps;

    @Column(name = "audit_reference")
    private Long auditReference;

    /** Optimistic-lock token. Starts at 1, +1 per write; stale writes conflict. */
    @Version
    @Column(name = "version", nullable = false)
    private Integer version;

    @PrePersist
    private void initVersion() {
        if (version == null) {
            version = 1;
        }
    }
}
