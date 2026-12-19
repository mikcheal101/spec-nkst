package com.mikkytrionze.auth.user.infrastructure.database.seed;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Structural validation of the canonical seed baseline: ids must be unique and every
 * role/user grant must reference an id that exists.
 */
class CanonicalBaselineLoaderTest {

    private final CanonicalBaselineLoader loader = new CanonicalBaselineLoader(new ObjectMapper());

    @Test
    void acceptsAConsistentBaseline() {
        assertDoesNotThrow(() -> loader.validate(baseline(
                List.of(permission(1L, "CHURCH:VIEW")),
                List.of(new CanonicalBaseline.RolePermissionSeed(1L, 1L)),
                List.of(new CanonicalBaseline.UserRoleSeed(1L, 1L)))));
    }

    @Test
    void rejectsDuplicatePermissionIds() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline(
                        List.of(permission(1L, "CHURCH:VIEW"), permission(1L, "CHURCH:READ")),
                        List.of(), List.of())));
        assertTrue(error.getMessage().contains("Duplicate permission id"));
    }

    @Test
    void rejectsDuplicatePermissionKeys() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline(
                        List.of(permission(1L, "CHURCH:VIEW"), permission(2L, "CHURCH:VIEW")),
                        List.of(), List.of())));
        assertTrue(error.getMessage().contains("Duplicate permission key"));
    }

    @Test
    void rejectsDuplicateRoleNames() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baselineOf(
                        List.of(new CanonicalBaseline.UserSeed(1L, "super-admin", null, "ACTIVE", true, 0)),
                        List.of(new CanonicalBaseline.RoleSeed(1L, "SUPER_ADMIN", "Super Admin", true, true, true),
                                new CanonicalBaseline.RoleSeed(2L, "SUPER_ADMIN", "Merged Twin", true, true, true)),
                        List.of(permission(1L, "CHURCH:VIEW")))));
        assertTrue(error.getMessage().contains("Duplicate role name"));
    }

    @Test
    void rejectsDuplicateUsernames() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baselineOf(
                        List.of(new CanonicalBaseline.UserSeed(1L, "super-admin", null, "ACTIVE", true, 0),
                                new CanonicalBaseline.UserSeed(2L, "super-admin", null, "ACTIVE", false, 0)),
                        List.of(new CanonicalBaseline.RoleSeed(1L, "SUPER_ADMIN", "Super Admin", true, true, true)),
                        List.of(permission(1L, "CHURCH:VIEW")))));
        assertTrue(error.getMessage().contains("Duplicate username"));
    }

    @Test
    void rejectsUnmanagedPermissionThatIsNotCatalogued() {
        CanonicalBaseline baseline = new CanonicalBaseline("1.0.0", "2026-11-22T00:00:00Z", Map.of(),
                List.of(new CanonicalBaseline.UserSeed(1L, "super-admin", null, "ACTIVE", true, 0)),
                List.of(new CanonicalBaseline.RoleSeed(1L, "SUPER_ADMIN", "Super Admin", true, true, true)),
                List.of(permission(1L, "CHURCH:VIEW")), List.of(), List.of(), Map.of(),
                List.of("AUDIT:READ"));
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline));
        assertTrue(error.getMessage().contains("unmanagedPermissions references missing permission key"));
    }

    @Test
    void rejectsRolePermissionReferencingAMissingPermission() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline(
                        List.of(permission(1L, "CHURCH:VIEW")),
                        List.of(new CanonicalBaseline.RolePermissionSeed(1L, 99L)),
                        List.of())));
        assertTrue(error.getMessage().contains("rolePermissions references missing permission id"));
    }

    @Test
    void rejectsUserRoleReferencingAMissingRole() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline(
                        List.of(permission(1L, "CHURCH:VIEW")),
                        List.of(),
                        List.of(new CanonicalBaseline.UserRoleSeed(1L, 99L)))));
        assertTrue(error.getMessage().contains("userRoles references missing role id"));
    }

    @Test
    void rejectsUserRoleReferencingAMissingUser() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline(
                        List.of(permission(1L, "CHURCH:VIEW")),
                        List.of(),
                        List.of(new CanonicalBaseline.UserRoleSeed(99L, 1L)))));
        assertTrue(error.getMessage().contains("userRoles references missing user id"));
    }

    private CanonicalBaseline baseline(List<CanonicalBaseline.PermissionSeed> permissions,
            List<CanonicalBaseline.RolePermissionSeed> rolePermissions,
            List<CanonicalBaseline.UserRoleSeed> userRoles) {
        return new CanonicalBaseline("1.0.0", "2026-11-22T00:00:00Z", Map.of(),
                List.of(new CanonicalBaseline.UserSeed(1L, "super-admin", null, "ACTIVE", true, 0)),
                List.of(new CanonicalBaseline.RoleSeed(1L, "SUPER_ADMIN", "Super Admin", true, true, true)),
                permissions, rolePermissions, userRoles, Map.of());
    }

    private CanonicalBaseline baselineOf(List<CanonicalBaseline.UserSeed> users,
            List<CanonicalBaseline.RoleSeed> roles,
            List<CanonicalBaseline.PermissionSeed> permissions) {
        return new CanonicalBaseline("1.0.0", "2026-11-22T00:00:00Z", Map.of(),
                users, roles, permissions, List.of(), List.of(), Map.of());
    }

    private CanonicalBaseline.PermissionSeed permission(long id, String key) {
        String[] parts = key.split(":");
        return new CanonicalBaseline.PermissionSeed(id, key, parts[0], parts[1],
                "CAN_" + parts[1] + "_" + parts[0], true);
    }
}
