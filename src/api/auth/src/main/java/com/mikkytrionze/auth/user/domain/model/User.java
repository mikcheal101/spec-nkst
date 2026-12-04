package com.mikkytrionze.auth.user.domain.model;

import com.mikkytrionze.auth.common.domain.model.Identity;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Data
@Entity
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "users")
@SuperBuilder(toBuilder = true)
@EqualsAndHashCode(callSuper = true)
public class User extends Identity {

    @Column(nullable = false, unique = true)
    private String username;

    @ToString.Exclude
    @Column(nullable = false)
    private String password;

    @Column(name = "full_name")
    private String fullName;

    @Column(name = "email")
    private String email;

    @Column(name = "phone_number")
    private String phoneNumber;

    @Builder.Default
    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword = false;

    @Column(name = "temporary_password_expires_at")
    private Instant temporaryPasswordExpiresAt;

    @Column(name = "password_issued_at")
    private Instant passwordIssuedAt;

    @Column(name = "password_issued_by")
    private Long passwordIssuedBy;

    @Column(name = "temporary_credential_consumed_at")
    private Instant temporaryCredentialConsumedAt;

    @Column(name = "profile_completed_at")
    private Instant profileCompletedAt;

    @Builder.Default
    @Column(name = "profile_required", nullable = false)
    private boolean profileRequired = false;

    @Builder.Default
    @Column(name = "credential_state_version", nullable = false)
    private long credentialStateVersion = 0L;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "account_status", nullable = false, length = 32)
    private AccountStatus accountStatus = AccountStatus.ACTIVE;

    @Builder.Default
    @Column(name = "is_root_super_admin", nullable = false)
    private boolean rootSuperAdmin = false;

    @Builder.Default
    @Column(name = "permission_epoch", nullable = false)
    private long permissionEpoch = 0L;

    /**
     * The member this account was provisioned for. Auto-linking is only allowed when this proof
     * matches the member id being linked; an existing account with no (or a different) proof
     * must complete an explicit ownership-verification step instead of being silently attached
     * by phone/email.
     */
    @Column(name = "provisioned_member_id")
    private Long provisionedMemberId;

    @Column(name = "last_security_change_at")
    private Instant lastSecurityChangeAt;

    @Builder.Default
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "user_permissions",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "permission_id"))
    private Set<Permission> permissions = new HashSet<>();
}
