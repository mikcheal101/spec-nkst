package com.mikkytrionze.churchmanagement.member.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * T185 (019-member-mobile-onboarding, Phase 15 Odin M8): durable photo idempotency ledger.
 *
 * <p>Maps the {@code member_photo_idempotency_keys} table created by migration
 * {@code 004-member-odin-idempotency} column for column. Its presence in the
 * persistence unit is the H2 parity fix (same pattern as
 * {@link MemberAuditEvent}): tests run with {@code liquibase.enabled=false} plus
 * {@code ddl-auto=create-drop}, so without this entity the table is missing and
 * the ledger reads/writes fail with {@code BadSqlGrammar}.
 *
 * <p>One row per tenant-scoped idempotency key
 * ({@code church_id}, {@code owner_member_id}, {@code idempotency_key}), pointing
 * at the single winning media asset. The database unique constraint
 * ({@code uq_member_photo_idem_key}) arbitrates concurrent first-persists: the
 * loser re-reads the winner and deletes its own duplicate row instead of
 * keeping two media objects. Services keep raw {@code JdbcTemplate} SQL for the
 * ledger (separate decision); this entity only guarantees the table exists
 * under {@code create-drop} with the exact migration shape.
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
@Table(
        name = "member_photo_idempotency_keys",
        uniqueConstraints = {
            @UniqueConstraint(name = "uq_member_photo_idem_key",
                    columnNames = {"church_id", "owner_member_id", "idempotency_key"})
        }
)
public class MemberPhotoIdempotencyKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "church_id", nullable = false)
    private Long churchId;

    @Column(name = "owner_member_id", nullable = false)
    private Long ownerMemberId;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "asset_id", nullable = false)
    private Long assetId;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
