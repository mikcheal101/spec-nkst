package com.mikkytrionze.auth.user.infrastructure.database;

import tools.jackson.databind.ObjectMapper;
import com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.roles.domain.service.PermissionService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaseline;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaselineLoader;
import com.mikkytrionze.auth.user.infrastructure.database.seed.SeedReconciliationReport;
import com.mikkytrionze.role.application.dto.ERole;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Reconciles the persisted permission/role/user graph against the canonical baseline.
 *
 * <p>Seed ownership is explicit, never inferred from the current grant graph: the
 * baseline owns every grant of a permission it catalogues unless that permission is
 * listed in {@code unmanagedPermissions} (AUDIT:READ). Consequently a grant of a managed
 * permission to a baseline role that the baseline does not declare is revoked at startup
 * even when an administrator made it deliberately; the revocation is written to the
 * reconciliation report as a warning. Grants of unmanaged permissions are
 * administrator-owned and survive reconciliation.</p>
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class Seeder {

    /** Owner read/write only — the seed file carries a live one-time credential. */
    private static final Set<PosixFilePermission> OWNER_ONLY =
            PosixFilePermissions.fromString("rw-------");

    private final PasswordEncoder passwordEncoder;
    private final PermissionService permissionService;
    private final PermissionRepository permissionRepository;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final CanonicalBaselineLoader baselineLoader;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final TemporaryCredentialService temporaryCredentialService;

    /**
     * Gitignored host directory mounted into the container. The generated credential is written
     * here exactly once; only this path is logged, never the value.
     */
    @Value("${auth.seed.rotation-output:/app/seed-output/super-admin-temporary-password.txt}")
    private String credentialOutputPath = "/app/seed-output/super-admin-temporary-password.txt";

    /**
     * Optional operator-supplied bootstrap password for the seeded root super-admin. When set,
     * it replaces the generated one-time credential so a fresh install has a known credential
     * and no plaintext has to be recovered from the pod. There is deliberately no default:
     * leaving it blank keeps the generated, write-once behaviour.
     */
    @Value("${auth.seed.initial-password:}")
    private String initialRootPassword = "";

    /**
     * Destination of the seed reconciliation report (HYG-US3-MAG-022). Artifact
     * destinations are environment facts: deployments override the path without code
     * edits. The default preserves the current location.
     */
    @Value("${auth.seed.reconciliation-report-path:" + AuthPolicyConstants.DEFAULT_SEED_RECONCILIATION_REPORT_PATH + "}")
    private String reconciliationReportPath = AuthPolicyConstants.DEFAULT_SEED_RECONCILIATION_REPORT_PATH;

    void setCredentialOutputPath(String credentialOutputPath) {
        this.credentialOutputPath = credentialOutputPath;
    }

    void setInitialRootPassword(String initialRootPassword) {
        this.initialRootPassword = initialRootPassword;
    }

    void setReconciliationReportPath(String reconciliationReportPath) {
        this.reconciliationReportPath = reconciliationReportPath;
    }

    @Bean
    CommandLineRunner seedDatabase() {
        // Reconciliation reads lazy role/user collections and mutates several aggregates.
        // Run it inside one transaction so those collections stay attached to the open
        // persistence context and the whole baseline reconciliation is atomic. Outside a
        // transaction, reading Role.permissions throws LazyInitializationException and the
        // app fails to start (visible as a restart loop under restart: unless-stopped).
        return args -> transactionTemplate.executeWithoutResult(status -> {
            CanonicalBaseline baseline = baselineLoader.load();
            SeedReconciliationReport report = SeedReconciliationReport.empty();
            Map<Long, Permission> permissionsById = reconcilePermissions(baseline, report);
            Map<Long, Role> rolesById = reconcileRoles(baseline, permissionsById, report);
            reconcileUsers(baseline, rolesById, report);
            writeReport(report);
            log.info("Seed reconciliation complete. created={}, updated={}, unchanged={}, warnings={}",
                    report.created().size(), report.updated().size(), report.unchanged().size(), report.warnings().size());
        });
    }

    private Map<Long, Permission> reconcilePermissions(CanonicalBaseline baseline, SeedReconciliationReport report) {
        Map<Long, Permission> byBaselineId = new HashMap<>();
        for (CanonicalBaseline.PermissionSeed seed : baseline.permissions()) {
            Optional<Permission> existing = permissionRepository.findByKey(seed.key());
            if (existing.isEmpty()) existing = permissionRepository.findByLegacyAlias(seed.legacyAlias());
            // Legacy rows only populated `name` (which held the alias) before the canonical
            // key/resource/action columns existed. Match on that name so reconciliation
            // updates the existing row instead of inserting a duplicate `permissions.name`.
            if (existing.isEmpty()) existing = permissionRepository.findByName(seed.legacyAlias());
            if (existing.isEmpty() && seed.resource() != null && seed.action() != null) {
                existing = permissionRepository.findByResourceAndAction(seed.resource(), seed.action());
            }
            Permission p = existing.orElseGet(() -> Permission.builder()
                    .createdAt(Instant.now()).createdBy("seed-baseline").build());
            boolean isNew = p.getId() == null;
            boolean changed = isNew
                    || !Objects.equals(p.getName(), seed.legacyAlias())
                    || !Objects.equals(p.getKey(), seed.key())
                    || !Objects.equals(p.getResource(), seed.resource())
                    || !Objects.equals(p.getAction(), seed.action())
                    || !Objects.equals(p.getLegacyAlias(), seed.legacyAlias())
                    || p.isActive() != Boolean.TRUE.equals(seed.active());
            p.setName(seed.legacyAlias());
            p.setKey(seed.key());
            p.setResource(seed.resource());
            p.setAction(seed.action());
            p.setLegacyAlias(seed.legacyAlias());
            p.setActive(Boolean.TRUE.equals(seed.active()));
            if (p.getCreatedBy() == null) p.setCreatedBy("seed-baseline");
            Permission saved = permissionRepository.save(p);
            byBaselineId.put(seed.id(), saved);
            if (isNew) report.addCreated("permission:" + seed.key());
            else if (changed) report.addUpdated("permission:" + seed.key());
            else report.addUnchanged("permission:" + seed.key());
        }
        return byBaselineId;
    }

    private Map<Long, Role> reconcileRoles(CanonicalBaseline baseline, Map<Long, Permission> permissionsById, SeedReconciliationReport report) {
        Map<Long, Set<Long>> rolePermIds = new HashMap<>();
        for (CanonicalBaseline.RolePermissionSeed rp : baseline.rolePermissions()) {
            rolePermIds.computeIfAbsent(rp.roleId(), k -> new HashSet<>()).add(rp.permissionId());
        }
        Set<String> baselinePermissionKeys = baseline.permissions().stream()
                .map(CanonicalBaseline.PermissionSeed::key)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        // Ownership is declared by the baseline, never inferred from the grant graph: a
        // permission the baseline stops granting everywhere must stay managed, otherwise
        // its last grants would silently survive. Only administrator-owned permissions
        // (AUDIT:READ) are exempt.
        Set<String> unmanagedPermissionKeys = baseline.unmanagedPermissions() == null ? Set.of()
                : baseline.unmanagedPermissions().stream()
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        Map<Long, Role> byBaselineId = new HashMap<>();
        for (CanonicalBaseline.RoleSeed seed : baseline.roles()) {
            ERole erole = ERole.valueOf(seed.name());
            Role role = roleRepository.findByName(erole).orElseGet(() -> Role.builder()
                    .name(erole).createdAt(Instant.now()).createdBy("seed-baseline").permissions(new HashSet<>()).build());
            boolean isNew = role.getId() == null;
            Set<Permission> desired = rolePermIds.getOrDefault(seed.id(), Set.of()).stream()
                    .map(permissionsById::get).filter(Objects::nonNull).collect(Collectors.toSet());
            Set<Permission> current = role.getPermissions() == null ? Set.of() : new HashSet<>(role.getPermissions());
            Set<Permission> reconciled = reconcileRolePermissions(
                    seed, current, desired, baselinePermissionKeys, unmanagedPermissionKeys, report);
            boolean changed = isNew
                    || !Objects.equals(role.getDisplayName(), seed.displayName())
                    || role.isSystem() != Boolean.TRUE.equals(seed.isSystem())
                    || role.isProtectedRole() != Boolean.TRUE.equals(seed.isProtected())
                    || role.isActive() != Boolean.TRUE.equals(seed.active())
                    || !samePermissionIds(current, reconciled);
            role.setDisplayName(seed.displayName());
            role.setSystem(Boolean.TRUE.equals(seed.isSystem()));
            role.setProtectedRole(Boolean.TRUE.equals(seed.isProtected()));
            role.setActive(Boolean.TRUE.equals(seed.active()));
            role.setPermissions(reconciled);
            if (role.getCreatedBy() == null) role.setCreatedBy("seed-baseline");
            Role saved = roleRepository.save(role);
            byBaselineId.put(seed.id(), saved);
            if (isNew) report.addCreated("role:" + seed.name());
            else if (changed) report.addUpdated("role:" + seed.name());
            else report.addUnchanged("role:" + seed.name());
        }
        return byBaselineId;
    }

    /**
     * Keeps administrator-owned grants, keeps still-desired baseline grants, adds desired
     * baseline grants, and drops managed grants the baseline removed. Dropped grants are
     * reported so a deliberate revocation is never silent.
     */
    private Set<Permission> reconcileRolePermissions(CanonicalBaseline.RoleSeed seed, Set<Permission> current,
            Set<Permission> desired, Set<String> baselinePermissionKeys,
            Set<String> unmanagedPermissionKeys, SeedReconciliationReport report) {
        Set<Long> desiredIds = desired.stream()
                .map(Permission::getId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Permission> reconciled = new HashSet<>(desired);
        for (Permission existing : current) {
            if (!isBaselineManagedGrant(existing, baselinePermissionKeys, unmanagedPermissionKeys)) {
                reconciled.add(existing);
            } else if (existing.getId() != null && !desiredIds.contains(existing.getId())) {
                report.addWarning("role:" + seed.name() + ": revoked baseline permission "
                        + permissionLabel(existing));
            }
        }
        return reconciled;
    }

    private boolean isBaselineManagedGrant(Permission permission, Set<String> baselinePermissionKeys,
            Set<String> unmanagedPermissionKeys) {
        String key = permission.getKey();
        if (key == null) return false;
        if (baselinePermissionKeys.contains(key)) return !unmanagedPermissionKeys.contains(key);
        // A permission the baseline used to catalogue but no longer lists was intentionally
        // removed; its seed-created grants must not survive as if an administrator made them.
        return "seed-baseline".equals(permission.getCreatedBy());
    }

    private String permissionLabel(Permission permission) {
        if (permission.getKey() != null) return permission.getKey();
        if (permission.getLegacyAlias() != null) return permission.getLegacyAlias();
        if (permission.getName() != null) return permission.getName();
        return String.valueOf(permission.getId());
    }

    private void reconcileUsers(CanonicalBaseline baseline, Map<Long, Role> rolesById, SeedReconciliationReport report) {
        Map<Long, Set<Long>> userRoleIds = new HashMap<>();
        if (baseline.userRoles() != null) {
            for (CanonicalBaseline.UserRoleSeed ur : baseline.userRoles()) {
                userRoleIds.computeIfAbsent(ur.userId(), k -> new HashSet<>()).add(ur.roleId());
            }
        }
        for (CanonicalBaseline.UserSeed seed : baseline.users()) {
            User user = userRepository.findByUsername(seed.username()).orElseGet(() -> User.builder()
                    .username(seed.username()).build());
            boolean isNew = user.getId() == null;
            boolean isRoot = Boolean.TRUE.equals(seed.isRootSuperAdmin());
            Set<Role> desiredRoles = userRoleIds.getOrDefault(seed.id(), Set.of()).stream()
                    .map(rolesById::get).filter(Objects::nonNull).collect(Collectors.toSet());
            boolean credentialMissing = user.getPassword() == null || user.getPassword().isBlank();
            if (credentialMissing) {
                if (isRoot) {
                    applyGeneratedRootCredential(user, seed);
                } else {
                    String hash = seed.passwordHash();
                    if (hash == null || hash.isBlank()) hash = passwordEncoder.encode("ChangeMe!123");
                    user.setPassword(hash);
                }
            }
            if (isNew) {
                if (isRoot) {
                    user.setFullName(null);
                    user.setEmail(null);
                    user.setPhoneNumber(null);
                    user.setProfileRequired(true);
                } else {
                    user.setFullName(seed.fullName());
                    user.setEmail(seed.email());
                    user.setPhoneNumber(seed.phoneNumber());
                    // Only the seeded root super-admin starts behind the profile gate. Every
                    // other seeded account (including member-linked identities) defaults false.
                    user.setProfileRequired(false);
                }
            } else if (!isRoot) {
                user.setProfileRequired(false);
            }
            AccountStatus status = seed.accountStatus() != null ? AccountStatus.valueOf(seed.accountStatus()) : AccountStatus.ACTIVE;
            // permissionEpoch is a monotonic invalidation counter (session cutoff, token
            // blacklist): seeding may initialise it but must never lower it, so the report
            // counts the epoch only when it is actually applied.
            boolean epochApplied = user.getPermissionEpoch() == 0L
                    && seed.permissionEpoch() != null && seed.permissionEpoch() != 0L;
            boolean changed = isNew
                    || user.getAccountStatus() != status
                    || user.isRootSuperAdmin() != Boolean.TRUE.equals(seed.isRootSuperAdmin())
                    || epochApplied
                    || !sameRoleIds(user.getRoles(), desiredRoles);
            user.setAccountStatus(status);
            user.setRootSuperAdmin(Boolean.TRUE.equals(seed.isRootSuperAdmin()));
            if (epochApplied) user.setPermissionEpoch(seed.permissionEpoch());
            user.setRoles(desiredRoles);
            userRepository.save(user);
            if (isNew) report.addCreated("user:" + seed.username());
            else if (changed) report.addUpdated("user:" + seed.username());
            else report.addUnchanged("user:" + seed.username());
        }
        enforceInvariants(report);
    }

    private void applyGeneratedRootCredential(User user, CanonicalBaseline.UserSeed seed) {
        PasswordIdentity identity = new PasswordIdentity(seed.username(), seed.phoneNumber(),
                seed.email(), seed.fullName());
        boolean operatorSupplied = initialRootPassword != null && !initialRootPassword.isBlank();
        TemporaryCredential credential = operatorSupplied
                ? temporaryCredentialService.issueFixed(identity, initialRootPassword)
                : temporaryCredentialService.issue(identity);
        user.setPassword(credential.hashedPassword());
        user.setMustChangePassword(true);
        user.setPasswordIssuedAt(credential.issuedAt());
        user.setTemporaryPasswordExpiresAt(credential.expiresAt());
        user.setTemporaryCredentialConsumedAt(null);
        user.setProfileRequired(true);
        user.setProfileCompletedAt(null);
        user.setCredentialStateVersion(user.getCredentialStateVersion() + 1);
        if (operatorSupplied) {
            // The operator already holds this credential; do not create a second plaintext copy.
            log.info("Applied the operator-supplied bootstrap credential for the root super-admin. "
                    + "A password change is required at first sign-in.");
        } else {
            emitSeedCredential(credential.plaintext());
        }
    }

    private void emitSeedCredential(String plaintext) {
        Path out = Path.of(credentialOutputPath);
        try {
            if (out.getParent() != null) Files.createDirectories(out.getParent());
            // The one-time root plaintext must not be readable by other local accounts: create
            // the file owner-read/write only, and tighten an existing file on every run.
            if (Files.notExists(out)) {
                try {
                    Files.createFile(out, PosixFilePermissions.asFileAttribute(OWNER_ONLY));
                } catch (UnsupportedOperationException nonPosix) {
                    Files.createFile(out);
                }
            }
            try {
                Files.setPosixFilePermissions(out, OWNER_ONLY);
            } catch (UnsupportedOperationException nonPosix) {
                // Non-POSIX filesystems (e.g. developer Windows) keep their platform defaults.
            }
            Files.writeString(out, plaintext, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            log.info("Seeded root super-admin temporary credential written to {}", out.toAbsolutePath());
        } catch (IOException ex) {
            // Fail fast: an unwritten credential would leave the fresh install unreachable.
            throw new IllegalStateException("Unable to write the seeded super-admin credential to "
                    + out.toAbsolutePath(), ex);
        }
    }

    private void enforceInvariants(SeedReconciliationReport report) {
        long activeRoots = userRepository.findAll().stream().filter(User::isRootSuperAdmin)
                .filter(u -> u.getAccountStatus() == AccountStatus.ACTIVE).count();
        if (activeRoots < 1) {
            report.addWarning("INVARIANT_VIOLATION: no active root super admin after reconciliation");
            throw new IllegalStateException("No active Root Super Admin after seed reconciliation");
        }
        roleRepository.findByName(ERole.SUPER_ADMIN).ifPresent(r -> {
            if (!r.isProtectedRole()) { r.setProtectedRole(true); r.setSystem(true); roleRepository.save(r); report.addUpdated("role:SUPER_ADMIN:protected"); }
        });
    }

    private boolean samePermissionIds(Set<Permission> a, Set<Permission> b) {
        Set<Long> as = a == null ? Set.of() : a.stream().map(Permission::getId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> bs = b == null ? Set.of() : b.stream().map(Permission::getId).filter(Objects::nonNull).collect(Collectors.toSet());
        return as.equals(bs);
    }

    private boolean sameRoleIds(Set<Role> a, Set<Role> b) {
        Set<Long> as = a == null ? Set.of() : a.stream().map(Role::getId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> bs = b == null ? Set.of() : b.stream().map(Role::getId).filter(Objects::nonNull).collect(Collectors.toSet());
        return as.equals(bs);
    }

    private void writeReport(SeedReconciliationReport report) {
        try {
            Path out = Path.of(reconciliationReportPath);
            Files.createDirectories(out.getParent());
            Files.writeString(out, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(report));
        } catch (Exception e) {
            log.warn("Failed to write seed reconciliation report: {}", e.getMessage());
        }
    }
}
