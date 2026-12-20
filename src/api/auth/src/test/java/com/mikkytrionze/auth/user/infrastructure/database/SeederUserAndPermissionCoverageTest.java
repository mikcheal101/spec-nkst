package com.mikkytrionze.auth.user.infrastructure.database;

import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaseline;
import com.mikkytrionze.role.application.dto.ERole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Branch coverage for permission reconciliation, user reconciliation and seed invariants of
 * {@link Seeder#seedDatabase()}, exercised through the real runner with stateful repositories.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SeederUserAndPermissionCoverageTest extends SeederCoverageFixture {

    @Test
    void emptyLookup_withMissingResourceOrAction_skipsTheResourceActionLookup() throws IOException {
        seed(baseline(List.of(), List.of(
                new CanonicalBaseline.PermissionSeed(1L, "NO:RESOURCE", null, "READ", "CAN_NO_RESOURCE", true),
                new CanonicalBaseline.PermissionSeed(2L, "NO:ACTION", "NO", null, "CAN_NO_ACTION", true))));

        verify(permissionRepository, never()).findByResourceAndAction(any(), any());
    }

    @Test
    void existingPermission_eachFieldDrift_isReportedUpdated() throws IOException {
        permissionsByKey.put("K:NAME", permission(1L, "K:NAME", "stale", "R", "A", "CAN_NAME", true));
        permissionsByKey.put("K:RES", permission(2L, "K:RES", "CAN_RES", "OTHER", "A", "CAN_RES", true));
        permissionsByKey.put("K:ACT", permission(3L, "K:ACT", "CAN_ACT", "R", "OTHER", "CAN_ACT", true));
        permissionsByKey.put("K:ALIAS", permission(4L, "K:ALIAS", "CAN_ALIAS", "R", "A", "OTHER", true));
        permissionsByKey.put("K:ACTIVE", permission(5L, "K:ACTIVE", "CAN_ACTIVE", "R", "A", "CAN_ACTIVE", false));

        seed(baseline(List.of(), List.of(
                new CanonicalBaseline.PermissionSeed(1L, "K:NAME", "R", "A", "CAN_NAME", true),
                new CanonicalBaseline.PermissionSeed(2L, "K:RES", "R", "A", "CAN_RES", true),
                new CanonicalBaseline.PermissionSeed(3L, "K:ACT", "R", "A", "CAN_ACT", true),
                new CanonicalBaseline.PermissionSeed(4L, "K:ALIAS", "R", "A", "CAN_ALIAS", true),
                new CanonicalBaseline.PermissionSeed(5L, "K:ACTIVE", "R", "A", "CAN_ACTIVE", true))));

        List<String> updated = report("updated");
        assertTrue(updated.containsAll(List.of("permission:K:NAME", "permission:K:RES",
                "permission:K:ACT", "permission:K:ALIAS", "permission:K:ACTIVE")), updated.toString());
        assertAll(
                () -> assertEquals("CAN_NAME", permissionsByKey.get("K:NAME").getName()),
                () -> assertEquals("R", permissionsByKey.get("K:RES").getResource()),
                () -> assertEquals("A", permissionsByKey.get("K:ACT").getAction()),
                () -> assertEquals("CAN_ALIAS", permissionsByKey.get("K:ALIAS").getLegacyAlias()),
                () -> assertTrue(permissionsByKey.get("K:ACTIVE").isActive()));
    }

    @Test
    void existingPermission_withoutCreatedBy_isStampedAsSeedOwned() throws IOException {
        permissionsByKey.put("K:OWNED", Permission.builder().id(1L).key("K:OWNED").name("ALIAS")
                .resource("R").action("A").legacyAlias("ALIAS").active(true).build());

        seed(baseline(List.of(), List.of(
                new CanonicalBaseline.PermissionSeed(1L, "K:OWNED", "R", "A", "ALIAS", true))));

        assertEquals("seed-baseline", permissionsByKey.get("K:OWNED").getCreatedBy());
        assertTrue(report("unchanged").contains("permission:K:OWNED"));
    }

    @Test
    void baselineWithNullUserRoles_assignsNoRoles() throws IOException {
        seed(baseline(List.of(), List.of(),
                List.of(new CanonicalBaseline.UserSeed(1L, "super-admin", null, "ACTIVE", true, 0)),
                null, List.of()));

        assertTrue(usersByUsername.get("super-admin").getRoles().isEmpty());
    }

    @Test
    void existingNonRootUser_withBlankPassword_getsFallbackCredential() throws IOException {
        usersByUsername.put("staff", User.builder().id(2L).username("staff").password("")
                .accountStatus(AccountStatus.ACTIVE).build());
        usersByUsername.put("warden", User.builder().id(3L).username("warden").password(" ")
                .accountStatus(AccountStatus.ACTIVE).build());

        seed(baseline(List.of(), List.of(),
                List.of(new CanonicalBaseline.UserSeed(1L, "staff", null, "ACTIVE", false, 0),
                        new CanonicalBaseline.UserSeed(2L, "warden", "", "ACTIVE", false, 0)),
                List.of(), List.of()));

        assertEquals("hashed", usersByUsername.get("staff").getPassword());
        assertEquals("hashed", usersByUsername.get("warden").getPassword());
        verify(passwordEncoder, times(2)).encode("ChangeMe!123");
    }

    @Test
    void seedWithNullAccountStatus_defaultsToActive() throws IOException {
        seed(baseline(List.of(), List.of(),
                List.of(new CanonicalBaseline.UserSeed(1L, "super-admin", null, null, true, 0)),
                List.of(), List.of()));

        assertEquals(AccountStatus.ACTIVE, usersByUsername.get("super-admin").getAccountStatus());
    }

    @Test
    void existingUser_eachMetadataDrift_isReportedUpdated() throws IOException {
        usersByUsername.put("status-drift", User.builder().id(11L).username("status-drift")
                .password("h").accountStatus(AccountStatus.ACTIVE).build());
        usersByUsername.put("root-drift", User.builder().id(12L).username("root-drift")
                .password("h").rootSuperAdmin(true).build());
        usersByUsername.put("role-drift", User.builder().id(14L).username("role-drift")
                .password("h").roles(new HashSet<>(Set.of(Role.builder().id(99L).name(ERole.PASTOR).build()))).build());
        usersByUsername.put("epoch-init", User.builder().id(15L).username("epoch-init").password("h").build());

        seed(baseline(List.of(), List.of(), List.of(
                new CanonicalBaseline.UserSeed(1L, "status-drift", "h", "SUSPENDED", false, 0),
                new CanonicalBaseline.UserSeed(2L, "root-drift", "h", "ACTIVE", false, 0),
                new CanonicalBaseline.UserSeed(4L, "role-drift", "h", "ACTIVE", false, 0),
                new CanonicalBaseline.UserSeed(5L, "epoch-init", "h", "ACTIVE", false, 7)),
                List.of(), List.of()));

        List<String> updated = report("updated");
        assertTrue(updated.containsAll(List.of("user:status-drift", "user:root-drift",
                "user:role-drift")), updated.toString());
        assertEquals(AccountStatus.SUSPENDED, usersByUsername.get("status-drift").getAccountStatus());
        assertEquals(7L, usersByUsername.get("epoch-init").getPermissionEpoch());
    }

    @Test
    void existingUser_withNonZeroEpoch_isPreservedAndNotReportedUpdated() throws IOException {
        usersByUsername.put("epoch-ahead", User.builder().id(31L).username("epoch-ahead")
                .password("h").permissionEpoch(9L).build());
        CanonicalBaseline baseline = baseline(List.of(), List.of(),
                List.of(new CanonicalBaseline.UserSeed(1L, "epoch-ahead", "h", "ACTIVE", false, 7)),
                List.of(), List.of());

        seed(baseline);
        assertEquals(9L, usersByUsername.get("epoch-ahead").getPermissionEpoch(),
                "a non-zero invalidation epoch must never be lowered by seeding");
        assertFalse(report("updated").contains("user:epoch-ahead"),
                "an unapplied epoch mismatch must not be reported as updated");

        seed(baseline);
        assertTrue(report("unchanged").contains("user:epoch-ahead"),
                "the second seed must report the user unchanged");
    }

    @Test
    void existingUserWithNullRoles_isComparedAsEmpty() throws IOException {
        usersByUsername.put("roleless", User.builder().id(21L).username("roleless")
                .password("h").roles(null).build());

        seed(baseline(List.of(), List.of(),
                List.of(new CanonicalBaseline.UserSeed(1L, "roleless", "h", "ACTIVE", false, 0)),
                List.of(), List.of()));

        assertTrue(usersByUsername.get("roleless").getRoles().isEmpty());
        assertTrue(report("unchanged").contains("user:roleless"));
    }

    @Test
    void noActiveRoot_abortsReconciliation() {
        when(userRepository.findAll()).thenReturn(List.of(User.builder().id(1L).username("root")
                .rootSuperAdmin(true).accountStatus(AccountStatus.SUSPENDED).build()));

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> seed(baseline(List.of(), List.of())));

        assertTrue(error.getMessage().contains("No active Root Super Admin"));
    }

    @Test
    void superAdminAlreadyProtected_isNotRewritten() throws IOException {
        Role protectedAdmin = Role.builder().id(5L).name(ERole.SUPER_ADMIN)
                .protectedRole(true).system(true).build();
        rolesByName.put(ERole.SUPER_ADMIN, protectedAdmin);

        seed(baseline(List.of(), List.of()));

        assertFalse(report("updated").contains("role:SUPER_ADMIN:protected"));
        verify(roleRepository, never()).save(protectedAdmin);
    }

    private static Permission permission(Long id, String key, String name, String resource, String action,
            String alias, boolean active) {
        return Permission.builder().id(id).key(key).name(name).resource(resource).action(action)
                .legacyAlias(alias).active(active).createdBy("seed-baseline").build();
    }
}
