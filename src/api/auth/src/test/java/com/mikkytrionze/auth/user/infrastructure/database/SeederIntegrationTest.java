package com.mikkytrionze.auth.user.infrastructure.database;

import tools.jackson.databind.ObjectMapper;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.roles.domain.service.PermissionService;
import com.mikkytrionze.auth.roles.application.service.PermissionServiceImpl;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaseline;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaselineLoader;
import com.mikkytrionze.role.application.dto.ERole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Idempotent seeder/bootstrap integration-style test (stateful in-memory repository simulation).
 * Verifies: run twice => no drift/duplicates/destructive loss; canonical 5-action matrix; Root Super Admin/protected metadata.
 */
@ExtendWith(MockitoExtension.class)
class SeederIntegrationTest {

    @Mock PasswordEncoder passwordEncoder;
    @Mock PermissionService permissionService;
    @Mock PermissionRepository permissionRepository;
    @Mock RoleRepository roleRepository;
    @Mock UserRepository userRepository;
    @Mock TransactionTemplate transactionTemplate;

    private final PasswordPolicyService passwordPolicyService = new PasswordPolicyService();
    private final Map<Long, Permission> permStore = new LinkedHashMap<>();
    private final Map<Long, Role> roleStore = new LinkedHashMap<>();
    private final Map<Long, User> userStore = new LinkedHashMap<>();
    private final AtomicLong permSeq = new AtomicLong(100);
    private final AtomicLong roleSeq = new AtomicLong(100);
    private final AtomicLong userSeq = new AtomicLong(100);
    private Path lastCredentialOutput;
    private Path lastReportPath;

    private Seeder newSeeder(CanonicalBaselineLoader loader) throws Exception {
        Path output = java.nio.file.Files.createTempDirectory("seed-output-it")
                .resolve("super-admin-temporary-password.txt");
        this.lastCredentialOutput = output;
        this.lastReportPath = output.getParent().resolve("seed-reconciliation-report.json");
        Seeder seeder = new Seeder(passwordEncoder, permissionService, permissionRepository, roleRepository,
                userRepository, loader, new ObjectMapper(), transactionTemplate,
                new TemporaryCredentialService(passwordPolicyService, passwordEncoder, 30, 30));
        seeder.setCredentialOutputPath(output.toString());
        seeder.setReconciliationReportPath(lastReportPath.toString());
        return seeder;
    }

    @BeforeEach
    void wireStatefulRepos() {
        lenient().doAnswer(invocation -> {
            Consumer<Object> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
        lenient().when(passwordEncoder.encode(anyString())).thenReturn("hashed");

        lenient().when(permissionRepository.findByKey(anyString())).thenAnswer(i -> permStore.values().stream().filter(p -> Objects.equals(p.getKey(), i.getArgument(0))).findFirst());
        lenient().when(permissionRepository.findByLegacyAlias(anyString())).thenAnswer(i -> permStore.values().stream().filter(p -> Objects.equals(p.getLegacyAlias(), i.getArgument(0))).findFirst());
        lenient().when(permissionRepository.findByResourceAndAction(anyString(), anyString())).thenAnswer(i -> permStore.values().stream().filter(p -> Objects.equals(p.getResource(), i.getArgument(0)) && Objects.equals(p.getAction(), i.getArgument(1))).findFirst());
        lenient().when(permissionRepository.findByName(anyString())).thenAnswer(i -> permStore.values().stream().filter(p -> Objects.equals(p.getName(), i.getArgument(0))).findFirst());
        lenient().when(permissionRepository.findAll()).thenAnswer(i -> new ArrayList<>(permStore.values()));
        lenient().when(permissionRepository.save(any(Permission.class))).thenAnswer(i -> {
            Permission p = i.getArgument(0);
            if (p.getId() == null) p.setId(permSeq.incrementAndGet());
            permStore.put(p.getId(), p);
            return p;
        });

        lenient().when(roleRepository.findByName(any(ERole.class))).thenAnswer(i -> roleStore.values().stream().filter(r -> r.getName() == i.getArgument(0)).findFirst());
        lenient().when(roleRepository.findAll()).thenAnswer(i -> new ArrayList<>(roleStore.values()));
        lenient().when(roleRepository.save(any(Role.class))).thenAnswer(i -> {
            Role r = i.getArgument(0);
            if (r.getId() == null) r.setId(roleSeq.incrementAndGet());
            roleStore.put(r.getId(), r);
            return r;
        });

        lenient().when(userRepository.findByUsername(anyString())).thenAnswer(i -> userStore.values().stream().filter(u -> Objects.equals(u.getUsername(), i.getArgument(0))).findFirst());
        lenient().when(userRepository.findAll()).thenAnswer(i -> new ArrayList<>(userStore.values()));
        lenient().when(userRepository.save(any(User.class))).thenAnswer(i -> {
            User u = i.getArgument(0);
            if (u.getId() == null) u.setId(userSeq.incrementAndGet());
            userStore.put(u.getId(), u);
            return u;
        });
    }

    @Test
    void seeder_isIdempotent_andReconcilesCanonicalBaseline() throws Exception {
        CanonicalBaselineLoader loader = new CanonicalBaselineLoader(new ObjectMapper());
        Seeder seeder = newSeeder(loader);

        seeder.seedDatabase().run();
        Snapshot first = snapshot();

        assertFalse(first.permissionKeys.isEmpty(), "permissions should be seeded");
        assertTrue(first.hasFiveActionMatrix, "canonical 5-action matrix must be present");
        assertTrue(first.roleNames.contains("SUPER_ADMIN"), "SUPER_ADMIN role must exist");
        assertTrue(first.superAdminProtected, "SUPER_ADMIN must be protected");
        assertTrue(first.activeRootSuperAdmins >= 1, "active Root Super Admin must exist");
        assertTrue(first.permissionKeys.contains("CHURCH:VIEW"), "canonical key CHURCH:VIEW expected");

        User root = userStore.values().stream().filter(User::isRootSuperAdmin).findFirst().orElseThrow();
        assertTrue(root.isProfileRequired(), "seeded root must start profile-gated");
        assertTrue(root.isMustChangePassword(), "seeded root must start rotation-gated");
        assertNull(root.getFullName());
        assertNull(root.getEmail());
        assertNull(root.getPhoneNumber());
        assertNull(root.getProfileCompletedAt());
        assertNotNull(root.getTemporaryPasswordExpiresAt());
        long ttlDays = java.time.temporal.ChronoUnit.DAYS.between(Instant.now(),
                root.getTemporaryPasswordExpiresAt());
        assertTrue(ttlDays >= 29 && ttlDays <= 30, "temporary credential TTL must be ~30 days");
        String plaintext = java.nio.file.Files.readString(lastCredentialOutput);
        assertTrue(plaintext.length() >= PasswordPolicyService.MIN_LENGTH);
        assertTrue(passwordPolicyService.validate(plaintext, plaintext, null,
                new PasswordPolicyService.PasswordIdentity("super-admin", null, null, null)).isEmpty(),
                "generated seed credential must satisfy the password policy");
        assertFalse(root.getPassword().contains(plaintext), "plaintext must never be stored");

        seeder.seedDatabase().run();
        Snapshot second = snapshot();

        assertEquals(first.permissionKeys, second.permissionKeys, "permission keys drifted");
        assertEquals(first.roleNames, second.roleNames, "role names drifted");
        assertEquals(first.permissionCount, second.permissionCount, "permission duplicates/drift detected");
        assertEquals(first.roleCount, second.roleCount, "role duplicates/drift detected");
        assertEquals(first.userCount, second.userCount, "user duplicates/destructive loss detected");
        assertEquals(first.activeRootSuperAdmins, second.activeRootSuperAdmins, "root super admin drifted");
        assertTrue(second.superAdminProtected, "SUPER_ADMIN must remain protected");
        assertTrue(second.hasFiveActionMatrix, "canonical 5-action matrix must remain present");
    }

    @Test
    void seeder_onlyProfileGatesTheRootSuperAdmin() throws Exception {
        CanonicalBaselineLoader loader = new CanonicalBaselineLoader(new ObjectMapper());
        CanonicalBaseline loaded = loader.load();
        CanonicalBaseline withStaff = new CanonicalBaseline(loaded.version(), loaded.capturedAt(),
                loaded.source(),
                List.of(
                        new CanonicalBaseline.UserSeed(1L, "super-admin", null, "ACTIVE", true, 0),
                        new CanonicalBaseline.UserSeed(2L, "staff-user", "existing-hash", "ACTIVE", false, 0)),
                loaded.roles(), loaded.permissions(), loaded.rolePermissions(),
                loaded.userRoles(), loaded.metadata(), loaded.unmanagedPermissions());
        CanonicalBaselineLoader staffLoader = mock(CanonicalBaselineLoader.class);
        when(staffLoader.load()).thenReturn(withStaff);

        Seeder seeder = newSeeder(staffLoader);
        seeder.seedDatabase().run();
        seeder.seedDatabase().run();

        User root = userStore.values().stream().filter(User::isRootSuperAdmin).findFirst().orElseThrow();
        User staff = userStore.values().stream().filter(u -> "staff-user".equals(u.getUsername()))
                .findFirst().orElseThrow();
        assertTrue(root.isProfileRequired());
        assertFalse(staff.isProfileRequired(), "non-root seeded accounts must never be profile-gated");
        assertFalse(staff.isMustChangePassword());
        assertEquals("existing-hash", staff.getPassword());
    }

    @Test
    void seeder_reconcilesLegacyNameOnlyPermissionsWithoutDuplicateInsert() throws Exception {
        CanonicalBaselineLoader loader = new CanonicalBaselineLoader(new ObjectMapper());
        CanonicalBaseline baseline = loader.load();

        // Simulate a pre-011 database: only `name` was populated (it held the legacy alias);
        // key_name / legacy_alias / resource / action were added later and are still null.
        long legacyId = 0;
        for (CanonicalBaseline.PermissionSeed seed : baseline.permissions()) {
            Permission legacy = Permission.builder()
                    .id(++legacyId)
                    .name(seed.legacyAlias())
                    .active(true)
                    .createdBy("legacy")
                    .build();
            permStore.put(legacy.getId(), legacy);
        }
        int legacyCount = permStore.size();

        Seeder seeder = newSeeder(loader);
        seeder.seedDatabase().run();
        seeder.seedDatabase().run();

        assertEquals(legacyCount, permStore.size(), "legacy rows must be reconciled in place, not duplicated");
        assertTrue(permStore.values().stream().allMatch(p -> p.getKey() != null), "canonical key must be backfilled onto legacy rows");
        assertTrue(permStore.values().stream().allMatch(p -> Objects.equals(p.getName(), p.getLegacyAlias())), "name and legacy alias must stay aligned");
    }

    @Test
    void seeder_preservesAdminGrantedPermissionsTheBaselineDoesNotManage() throws Exception {
        Seeder seeder = newSeeder(new CanonicalBaselineLoader(new ObjectMapper()));
        seeder.seedDatabase().run();

        Permission auditRead = permStore.values().stream()
                .filter(p -> "AUDIT:READ".equals(p.getKey())).findFirst().orElseThrow();
        Role superAdmin = roleStore.values().stream()
                .filter(r -> r.getName() == ERole.SUPER_ADMIN).findFirst().orElseThrow();
        superAdmin.getPermissions().add(auditRead);

        seeder.seedDatabase().run();

        Role reseeded = roleStore.values().stream()
                .filter(r -> r.getName() == ERole.SUPER_ADMIN).findFirst().orElseThrow();
        assertTrue(reseeded.getPermissions().stream().anyMatch(p -> "AUDIT:READ".equals(p.getKey())),
                "a grant the baseline does not manage must survive reconciliation");
    }

    @Test
    void seeder_revokesBaselineManagedGrantsRemovedFromTheBaseline() throws Exception {
        CanonicalBaselineLoader loader = new CanonicalBaselineLoader(new ObjectMapper());
        Seeder seeder = newSeeder(loader);
        seeder.seedDatabase().run();

        CanonicalBaseline baseline = loader.load();
        long churchViewId = baseline.permissions().stream()
                .filter(p -> "CHURCH:VIEW".equals(p.key())).findFirst().orElseThrow().id();
        List<CanonicalBaseline.RolePermissionSeed> prunedGrants = baseline.rolePermissions().stream()
                .filter(rp -> !(rp.roleId().equals(1L) && rp.permissionId().equals(churchViewId)))
                .toList();
        CanonicalBaseline pruned = new CanonicalBaseline(baseline.version(), baseline.capturedAt(),
                baseline.source(), baseline.users(), baseline.roles(), baseline.permissions(),
                prunedGrants, baseline.userRoles(), baseline.metadata(), baseline.unmanagedPermissions());
        CanonicalBaselineLoader prunedLoader = mock(CanonicalBaselineLoader.class);
        when(prunedLoader.load()).thenReturn(pruned);
        newSeeder(prunedLoader).seedDatabase().run();

        Role superAdmin = roleStore.values().stream()
                .filter(r -> r.getName() == ERole.SUPER_ADMIN).findFirst().orElseThrow();
        Role pastor = roleStore.values().stream()
                .filter(r -> r.getName() == ERole.PASTOR).findFirst().orElseThrow();
        assertFalse(superAdmin.getPermissions().stream().anyMatch(p -> "CHURCH:VIEW".equals(p.getKey())),
                "a baseline-managed grant removed from the baseline must be revoked");
        assertTrue(pastor.getPermissions().stream().anyMatch(p -> "CHURCH:VIEW".equals(p.getKey())),
                "the baseline still manages CHURCH:VIEW for other roles");
        assertTrue(reportWarnings().stream()
                        .anyMatch(w -> w.contains("revoked baseline permission CHURCH:VIEW")),
                "a deliberate revocation must be reported in the warnings array");
    }

    @Test
    void seeder_revokesEveryGrantWhenTheBaselineRemovesTheLastGrantOfAPermission() throws Exception {
        CanonicalBaselineLoader loader = new CanonicalBaselineLoader(new ObjectMapper());
        Seeder seeder = newSeeder(loader);
        seeder.seedDatabase().run();

        CanonicalBaseline baseline = loader.load();
        long churchViewId = baseline.permissions().stream()
                .filter(p -> "CHURCH:VIEW".equals(p.key())).findFirst().orElseThrow().id();
        List<CanonicalBaseline.RolePermissionSeed> withoutAnyChurchView = baseline.rolePermissions().stream()
                .filter(rp -> !rp.permissionId().equals(churchViewId))
                .toList();
        assertTrue(withoutAnyChurchView.size() < baseline.rolePermissions().size(),
                "precondition: the baseline must grant CHURCH:VIEW to at least one role");
        CanonicalBaseline pruned = new CanonicalBaseline(baseline.version(), baseline.capturedAt(),
                baseline.source(), baseline.users(), baseline.roles(), baseline.permissions(),
                withoutAnyChurchView, baseline.userRoles(), baseline.metadata(),
                baseline.unmanagedPermissions());
        CanonicalBaselineLoader prunedLoader = mock(CanonicalBaselineLoader.class);
        when(prunedLoader.load()).thenReturn(pruned);
        newSeeder(prunedLoader).seedDatabase().run();

        assertTrue(roleStore.values().stream().noneMatch(r -> r.getPermissions().stream()
                        .anyMatch(p -> "CHURCH:VIEW".equals(p.getKey()))),
                "removing every baseline grant of a still-catalogued permission must revoke it everywhere");
        assertTrue(reportWarnings().stream()
                        .anyMatch(w -> w.contains("revoked baseline permission CHURCH:VIEW")),
                "the last-grant revocation must be reported");
    }

    @Test
    void seeder_createsAuditReadExactlyOnceAndGrantsItToNoBaselineRole() throws Exception {
        Seeder seeder = newSeeder(new CanonicalBaselineLoader(new ObjectMapper()));
        seeder.seedDatabase().run();
        seeder.seedDatabase().run();

        List<Permission> auditReads = permStore.values().stream()
                .filter(p -> "AUDIT:READ".equals(p.getKey())).toList();
        assertEquals(1, auditReads.size(), "AUDIT:READ must exist exactly once after two seeds");
        Permission auditRead = auditReads.get(0);
        assertEquals("CAN_READ_AUDIT", auditRead.getName());
        assertEquals("AUDIT", auditRead.getResource());
        assertEquals("READ", auditRead.getAction());
        assertTrue(roleStore.values().stream()
                        .noneMatch(r -> r.getPermissions().stream()
                                .anyMatch(p -> Objects.equals(p.getId(), auditRead.getId()))),
                "the baseline must grant AUDIT:READ to no role");
    }

    private List<String> reportWarnings() throws Exception {
        List<String> warnings = new ArrayList<>();
        for (tools.jackson.databind.JsonNode warning : new ObjectMapper()
                .readTree(java.nio.file.Files.readString(lastReportPath)).path("warnings")) {
            warnings.add(warning.asText());
        }
        return warnings;
    }

    private Snapshot snapshot() {
        Set<String> keys = permStore.values().stream().map(Permission::getKey).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<String> actions = permStore.values().stream().map(Permission::getAction).filter(Objects::nonNull).collect(Collectors.toSet());
        boolean five = actions.containsAll(Set.of("CREATE", "READ", "VIEW", "UPDATE", "DELETE"));
        Set<String> roles = roleStore.values().stream().map(r -> r.getName().name()).collect(Collectors.toSet());
        boolean superProtected = roleStore.values().stream().filter(r -> r.getName() == ERole.SUPER_ADMIN).anyMatch(Role::isProtectedRole);
        long roots = userStore.values().stream().filter(User::isRootSuperAdmin).filter(u -> u.getAccountStatus() == AccountStatus.ACTIVE).count();
        return new Snapshot(keys, roles, superProtected, roots, five, permStore.size(), roleStore.size(), userStore.size());
    }

    private record Snapshot(Set<String> permissionKeys, Set<String> roleNames, boolean superAdminProtected, long activeRootSuperAdmins, boolean hasFiveActionMatrix, int permissionCount, int roleCount, int userCount) {}
}
