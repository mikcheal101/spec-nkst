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
                List.of(new CanonicalBaseline.UserRoleSeed(1L, 1L))), new byte[0]));
    }

    @Test
    void rejectsDuplicatePermissionIds() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline(
                        List.of(permission(1L, "CHURCH:VIEW"), permission(1L, "CHURCH:READ")),
                        List.of(), List.of()), new byte[0]));
        assertTrue(error.getMessage().contains("Duplicate permission id"));
    }

    @Test
    void rejectsRolePermissionReferencingAMissingPermission() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline(
                        List.of(permission(1L, "CHURCH:VIEW")),
                        List.of(new CanonicalBaseline.RolePermissionSeed(1L, 99L)),
                        List.of()), new byte[0]));
        assertTrue(error.getMessage().contains("rolePermissions references missing permission id"));
    }

    @Test
    void rejectsUserRoleReferencingAMissingRole() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline(
                        List.of(permission(1L, "CHURCH:VIEW")),
                        List.of(),
                        List.of(new CanonicalBaseline.UserRoleSeed(1L, 99L))), new byte[0]));
        assertTrue(error.getMessage().contains("userRoles references missing role id"));
    }

    @Test
    void rejectsUserRoleReferencingAMissingUser() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> loader.validate(baseline(
                        List.of(permission(1L, "CHURCH:VIEW")),
                        List.of(),
                        List.of(new CanonicalBaseline.UserRoleSeed(99L, 1L))), new byte[0]));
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

    private CanonicalBaseline.PermissionSeed permission(long id, String key) {
        String[] parts = key.split(":");
        return new CanonicalBaseline.PermissionSeed(id, key, parts[0], parts[1],
                "CAN_" + parts[1] + "_" + parts[0], true);
    }
}
