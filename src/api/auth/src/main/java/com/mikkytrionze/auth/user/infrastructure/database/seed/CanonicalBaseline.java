package com.mikkytrionze.auth.user.infrastructure.database.seed;

import java.util.List;
import java.util.Map;

public record CanonicalBaseline(
        String version,
        String capturedAt,
        Map<String, Object> source,
        List<UserSeed> users,
        List<RoleSeed> roles,
        List<PermissionSeed> permissions,
        List<RolePermissionSeed> rolePermissions,
        List<UserRoleSeed> userRoles,
        Map<String, Object> metadata,
        /*
         * Canonical permission keys whose grants the baseline does NOT own. The seed owns
         * every grant of a catalogued permission except these: administrators own grants of
         * an unmanaged permission (AUDIT:READ), so their grants survive reconciliation.
         * Absent means empty, i.e. the seed owns every catalogued grant (fail-closed).
         */
        List<String> unmanagedPermissions
) {
    /** Backwards-compatible shape: nothing is marked administrator-owned. */
    public CanonicalBaseline(String version, String capturedAt, Map<String, Object> source,
            List<UserSeed> users, List<RoleSeed> roles, List<PermissionSeed> permissions,
            List<RolePermissionSeed> rolePermissions, List<UserRoleSeed> userRoles,
            Map<String, Object> metadata) {
        this(version, capturedAt, source, users, roles, permissions, rolePermissions, userRoles,
                metadata, List.of());
    }
    public record UserSeed(Long id, String username, String passwordHash, String accountStatus,
                           Boolean isRootSuperAdmin, Integer permissionEpoch, Boolean profileRequired,
                           String fullName, String email, String phoneNumber) {
        /** Backwards-compatible seed shape for callers that do not describe a profile. */
        public UserSeed(Long id, String username, String passwordHash, String accountStatus,
                        Boolean isRootSuperAdmin, Integer permissionEpoch) {
            this(id, username, passwordHash, accountStatus, isRootSuperAdmin, permissionEpoch,
                    null, null, null, null);
        }
    }
    public record RoleSeed(Long id, String name, String displayName, Boolean isSystem, Boolean isProtected, Boolean active) {}
    public record PermissionSeed(Long id, String key, String resource, String action, String legacyAlias, Boolean active) {}
    public record RolePermissionSeed(Long roleId, Long permissionId) {}
    public record UserRoleSeed(Long userId, Long roleId) {}
}
