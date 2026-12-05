package com.mikkytrionze.auth.user.domain.model;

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

import java.time.Instant;

/**
 * A role grant for a member that has no linked login yet. Deacon/elder promotions are allowed
 * for accountless members; the grant is persisted here instead of throwing in the consumer and
 * is applied when the member is linked to an account.
 */
@Getter
@Setter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "pending_role_grants", uniqueConstraints = {
        @UniqueConstraint(name = "ux_pending_role_grant_member_role",
                columnNames = {"member_id", "role_name"})
})
public class PendingRoleGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "role_name", nullable = false, length = 64)
    private String roleName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
