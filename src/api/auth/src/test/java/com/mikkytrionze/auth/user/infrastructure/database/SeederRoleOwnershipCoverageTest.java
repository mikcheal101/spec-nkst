package com.mikkytrionze.auth.user.infrastructure.database;

import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Branch coverage for the role/grant ownership paths of {@link Seeder#seedDatabase()},
 * focused on the reconciliation ownership rules introduced on this branch (028).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SeederRoleOwnershipCoverageTest extends SeederCoverageFixture {

    @Test
    void existingRole_eachMetadataDrift_isReportedUpdated() throws IOException {
        rolesByName.put(ERole.PASTOR, Role.builder().id(1L).name(ERole.PASTOR)
                .displayName("stale").system(false).protectedRole(false).active(true)
                .createdBy("seed-baseline").permissions(new HashSet<>()).build());
        rolesByName.put(ERole.ELDER, Role.builder().id(2L).name(ERole.ELDER)
                .displayName("Elder").system(false).protectedRole(false).active(true)
                .createdBy("seed-baseline").permissions(new HashSet<>()).build());
        rolesByName.put(ERole.DEACON, Role.builder().id(3L).name(ERole.DEACON)
                .displayName("Deacon").system(true).protectedRole(false).active(true)
                .createdBy("seed-baseline").permissions(new HashSet<>()).build());
        rolesByName.put(ERole.TREASURER, Role.builder().id(4L).name(ERole.TREASURER)
                .displayName("Treasurer").system(true).protectedRole(true).active(false)
                .createdBy("seed-baseline").permissions(new HashSet<>()).build());

        seed(baseline(List.of(
                new CanonicalBaseline.RoleSeed(1L, "PASTOR", "Pastor", false, false, true),
                new CanonicalBaseline.RoleSeed(2L, "ELDER", "Elder", true, false, true),
                new CanonicalBaseline.RoleSeed(3L, "DEACON", "Deacon", true, true, true),
                new CanonicalBaseline.RoleSeed(4L, "TREASURER", "Treasurer", true, true, true)), List.of()));

        List<String> updated = report("updated");
        assertTrue(updated.containsAll(List.of(
                "role:PASTOR", "role:ELDER", "role:DEACON", "role:TREASURER")), updated.toString());
        Role pastor = rolesByName.get(ERole.PASTOR);
        Role elder = rolesByName.get(ERole.ELDER);
        Role deacon = rolesByName.get(ERole.DEACON);
        Role treasurer = rolesByName.get(ERole.TREASURER);
        assertAll(
                () -> assertEquals("Pastor", pastor.getDisplayName(), "displayName drift must be applied"),
                () -> assertTrue(elder.isSystem(), "system drift must be applied"),
                () -> assertTrue(deacon.isProtectedRole(), "protected drift must be applied"),
                () -> assertTrue(treasurer.isActive(), "active drift must be applied"));
    }

    @Test
    void existingRole_withoutCreatedBy_isStampedAsSeedOwned() throws IOException {
        rolesByName.put(ERole.PASTOR, Role.builder().id(1L).name(ERole.PASTOR)
                .displayName("Pastor").system(false).protectedRole(false).active(true)
                .permissions(new HashSet<>()).build());

        seed(baseline(List.of(new CanonicalBaseline.RoleSeed(1L, "PASTOR", "Pastor", false, false, true)),
                List.of()));

        assertEquals("seed-baseline", rolesByName.get(ERole.PASTOR).getCreatedBy());
        assertTrue(report("unchanged").contains("role:PASTOR"));
    }

    @Test
    void existingRole_withNullPermissions_isReconciledAsEmpty() throws IOException {
        rolesByName.put(ERole.PASTOR, Role.builder().id(1L).name(ERole.PASTOR)
                .displayName("Pastor").system(false).protectedRole(false).active(true)
                .createdBy("seed-baseline").permissions(null).build());

        seed(baseline(List.of(new CanonicalBaseline.RoleSeed(1L, "PASTOR", "Pastor", false, false, true)),
                List.of()));

        assertTrue(rolesByName.get(ERole.PASTOR).getPermissions().isEmpty());
    }

    @Test
    void baselineWithoutUnmanagedPermissions_ownsEveryCataloguedGrant() throws IOException {
        Permission churchView = Permission.builder().id(5L).key("CHURCH:VIEW").name("CAN_VIEW_CHURCH")
                .legacyAlias("CAN_VIEW_CHURCH").resource("CHURCH").action("VIEW").active(true)
                .createdBy("seed-baseline").build();
        rolesByName.put(ERole.PASTOR, Role.builder().id(1L).name(ERole.PASTOR)
                .displayName("Pastor").system(false).protectedRole(false).active(true)
                .createdBy("seed-baseline").permissions(new HashSet<>(Set.of(churchView))).build());

        seed(baseline(List.of(new CanonicalBaseline.RoleSeed(1L, "PASTOR", "Pastor", false, false, true)),
                List.of(new CanonicalBaseline.PermissionSeed(1L, "CHURCH:VIEW", "CHURCH", "VIEW",
                        "CAN_VIEW_CHURCH", true)),
                List.of(), List.of(), null));

        assertTrue(rolesByName.get(ERole.PASTOR).getPermissions().isEmpty());
        assertTrue(report("warnings").stream()
                .anyMatch(w -> w.contains("revoked baseline permission CHURCH:VIEW")));
    }

    @Test
    void managedGrantWithNullId_isDroppedWithoutRevocationWarning() throws IOException {
        Permission unsaved = Permission.builder().key("CHURCH:VIEW").name("CAN_VIEW_CHURCH")
                .legacyAlias("CAN_VIEW_CHURCH").resource("CHURCH").action("VIEW").active(true)
                .createdBy("seed-baseline").build();
        rolesByName.put(ERole.PASTOR, Role.builder().id(1L).name(ERole.PASTOR)
                .displayName("Pastor").system(false).protectedRole(false).active(true)
                .createdBy("seed-baseline").permissions(new HashSet<>(Set.of(unsaved))).build());

        seed(baseline(List.of(new CanonicalBaseline.RoleSeed(1L, "PASTOR", "Pastor", false, false, true)),
                List.of(new CanonicalBaseline.PermissionSeed(1L, "CHURCH:VIEW", "CHURCH", "VIEW",
                        "CAN_VIEW_CHURCH", true))));

        assertTrue(rolesByName.get(ERole.PASTOR).getPermissions().isEmpty());
        assertTrue(report("warnings").isEmpty());
    }

    @Test
    void keylessSeedOwnedGrant_hasNoBaselineOwner_andSurvives() throws IOException {
        // A grant without a key cannot be matched to the baseline catalogue. Even when the
        // seed created it, it is administrator-owned: the key == null guard keeps it.
        Permission keylessSeedGrant = permission(9L, null, "seed-baseline");
        rolesByName.put(ERole.PASTOR, Role.builder().id(1L).name(ERole.PASTOR)
                .displayName("Pastor").system(false).protectedRole(false).active(true)
                .createdBy("seed-baseline")
                .permissions(new HashSet<>(Set.of(keylessSeedGrant))).build());

        seed(baseline(List.of(new CanonicalBaseline.RoleSeed(1L, "PASTOR", "Pastor", false, false, true)),
                List.of()));

        assertTrue(rolesByName.get(ERole.PASTOR).getPermissions().contains(keylessSeedGrant),
                "a keyless grant must survive reconciliation");
        assertTrue(report("warnings").isEmpty(), "a keyless grant must not be reported as revoked");
    }

    @Test
    void grantOwnership_followsTheKeyThenTheSeedCreator() throws IOException {
        Permission adminGrant = permission(7L, "CUSTOM:KEY", "admin");
        Permission unknownSeedGrant = permission(8L, "OLD:KEY", "seed-baseline");
        Permission keylessGrant = permission(9L, null, "admin");
        rolesByName.put(ERole.PASTOR, Role.builder().id(1L).name(ERole.PASTOR)
                .displayName("Pastor").system(false).protectedRole(false).active(true)
                .createdBy("seed-baseline")
                .permissions(new HashSet<>(Set.of(adminGrant, unknownSeedGrant, keylessGrant))).build());

        seed(baseline(List.of(new CanonicalBaseline.RoleSeed(1L, "PASTOR", "Pastor", false, false, true)),
                List.of()));

        Set<Permission> reconciled = rolesByName.get(ERole.PASTOR).getPermissions();
        assertTrue(reconciled.contains(adminGrant));
        assertTrue(reconciled.contains(keylessGrant));
        assertFalse(reconciled.contains(unknownSeedGrant));
        assertTrue(report("warnings").stream()
                .anyMatch(w -> w.contains("revoked baseline permission OLD:KEY")));
    }
}
