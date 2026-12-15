package com.mikkytrionze.churchmanagement.member.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * Audit follow-up for T052 (019-member-mobile-onboarding): one audit event per status change
 * (FR-315).
 *
 * <p>Maps the {@code member_audit_events} table created by migration
 * {@code 003-member-onboarding} column for column. The table carries no
 * {@code created_at}/{@code updated_at}/{@code created_by}/{@code updated_by}/{@code deleted}
 * columns, so this entity deliberately does NOT extend
 * {@link com.mikkytrionze.churchmanagement.shared.domain.Auditable} — the same
 * reasoning documented on {@link MemberVerificationStatus}. There is no {@code deleted} column,
 * so no {@code @SQLRestriction} applies.
 *
 * <p>It also deliberately does NOT extend
 * {@link com.mikkytrionze.churchmanagement.shared.domain.Identity}: that mapped
 * superclass uses {@code GenerationType.SEQUENCE} ({@code identity_seq}), under which
 * {@code ddl-auto=create-drop} emits {@code id bigint not null} with no default, so the raw
 * {@code JdbcTemplate} audit INSERTs in {@code MemberVerificationService} (which omit
 * {@code id} and rely on {@code RETURN_GENERATED_KEYS}) fail with
 * {@code NULL not allowed for column ID} → 409. The migration defines
 * {@code id BIGINT autoIncrement=true}, so this entity declares its own
 * {@code GenerationType.IDENTITY} id to match: {@code create-drop} then emits
 * {@code id bigint auto_increment primary key} on H2/MySQL and raw INSERTs without
 * {@code id} work everywhere.
 *
 * <p>Its presence in the persistence unit is the fix: tests run with
 * {@code liquibase.enabled=false} plus {@code ddl-auto=create-drop}, so without this entity the
 * table is missing and the raw {@code JdbcTemplate} audit INSERTs/COUNTs in
 * {@code MemberVerificationService}/{@code MemberProfileService} fail with
 * {@code BadSqlGrammar}. The services keep their raw SQL (separate decision); this entity only
 * guarantees the table exists under {@code create-drop} with the exact migration shape.
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Table(
        name = "member_audit_events",
        indexes = {
            @Index(name = "idx_member_audit_subject",
                    columnList = "subject_member_id, event_at"),
            @Index(name = "idx_member_audit_church_event",
                    columnList = "church_id, event_at")
        },
        uniqueConstraints = {
            // T176 (019-member-mobile-onboarding, Phase 15 Odin H4): one stored
            // replay per (subject, event, outcome, target, key). Mirrors
            // migration 004-member-odin-idempotency for production; enforced
            // here under create-drop (tests run with liquibase disabled).
            // Nullable idempotency_key keeps unkeyed transitions unconstrained.
            @UniqueConstraint(name = "uq_member_audit_idem_replay",
                    columnNames = {"subject_member_id", "event_type", "outcome",
                        "new_status", "idempotency_key"})
        }
)
@SuperBuilder(toBuilder = true)
public class MemberAuditEvent {

    @Id
    @EqualsAndHashCode.Include
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Event category (data-model AuditEvent: exactly these seven values exist).
     *
     * <p>{@code event_type} is declared {@code VARCHAR(32)} (not a native
     * {@code ENUM}): the queue-view writer persists the lowercase
     * {@code queue_view} token via raw SQL, and Hibernate must store that
     * token verbatim instead of canonicalising it to the constant name.
     * Production DDL is owned by migration 003 (already {@code VARCHAR(32)});
     * this definition only shapes {@code ddl-auto=create-drop} test schemas.
     */
    public enum EventType {
        AUTHENTICATION,
        ROTATION,
        SUBMIT,
        STATUS_CHANGE,
        ACCESS_DENIAL,
        RATE_LIMIT,
        /**
         * Queue-view read receipt (026-member-verification-review FR-019).
         * Persisted lowercase ({@code queue_view}) by the raw-SQL writer in
         * {@code MemberVerificationQueueAuditSupport} to match the existing
         * ledger vocabulary; JPA never maps this constant from a row.
         */
        QUEUE_VIEW
    }

    /** Event outcome (data-model AuditEvent: exactly these three values exist). */
    public enum Outcome {
        SUCCESS,
        DENIED,
        FAILED
    }

    /**
     * Status vocabulary for {@code prior_status}/{@code new_status} (data-model AuditEvent:
     * exactly these five values exist).
     *
     * <p>Constants are intentionally lowercase so {@code @Enumerated(STRING)} persists the
     * vocabulary verbatim ({@code onboarding_incomplete}, {@code pending_verification},
     * {@code verified}, {@code rejected}, {@code none}), matching the raw-SQL audit writes and
     * the {@link MemberVerificationStatus} string constants. Uppercase constants would persist
     * different values and loosen the data-model constraint.
     */
    public enum VerificationStatus {
        onboarding_incomplete,
        pending_verification,
        verified,
        rejected,
        none
    }

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 32,
            columnDefinition = "VARCHAR(32)")
    private EventType eventType;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "subject_member_id", nullable = false)
    private Long subjectMemberId;

    @Column(name = "church_id")
    private Long churchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "prior_status", length = 32)
    private VerificationStatus priorStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", length = 32)
    private VerificationStatus newStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 16)
    private Outcome outcome;

    @Column(name = "reason_text", columnDefinition = "TEXT")
    private String reasonText;

    /**
     * First-class queue-view context (026-member-verification-review T061,
     * FR-019): actor roles, church scope, query filter context, and caller
     * correlation. Written alongside {@code reasonText}, which keeps the
     * legacy JSON envelope during transition; both carry the same values.
     *
     * <p>Width is VARCHAR(2048) (v2/024, ASD-STE100 F4): live authority sets
     * joined with commas exceeded the original 023 VARCHAR(512), so the
     * writer hard-caps the joined string to this width in code and the
     * column carries the widened bound. Keep this length and the 024
     * retype in sync.
     */
    @Column(name = "actor_roles", length = 2048)
    private String actorRoles;

    @Column(name = "scope", length = 64)
    private String scope;

    @Column(name = "filter_context", length = 512)
    private String filterContext;

    @Column(name = "correlation_id", length = 128)
    private String correlationId;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    @Column(name = "event_at", nullable = false)
    private LocalDateTime eventAt;
}
