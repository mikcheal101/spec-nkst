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

import java.time.Instant;

/** Durable idempotency marker for the {@code (memberId, userId)} user-updated link. */
@Getter
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "member_user_links", uniqueConstraints = {
        @UniqueConstraint(name = "ux_member_user_link", columnNames = {"member_id", "user_id"})
})
public class MemberUserLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "linked_at", nullable = false)
    private Instant linkedAt;
}
