package com.mikkytrionze.auth.user.infrastructure.database.seed;

import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class CanonicalBaselineLoader {
    private final ObjectMapper objectMapper;

    public CanonicalBaseline load() {
        try (InputStream is = new ClassPathResource("seed/canonical-baseline.json").getInputStream()) {
            CanonicalBaseline baseline = objectMapper.readValue(is.readAllBytes(), CanonicalBaseline.class);
            validate(baseline);
            return baseline;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load canonical seed baseline", e);
        }
    }

    void validate(CanonicalBaseline b) {
        if (b.version() == null || b.version().isBlank()) throw new IllegalStateException("Seed baseline version missing");
        if (b.permissions() == null || b.roles() == null || b.users() == null) throw new IllegalStateException("Seed baseline missing required sections");
        Set<Long> permissionIds = new HashSet<>();
        Set<String> permissionKeys = validatePermissions(b.permissions(), permissionIds);
        Set<Long> roleIds = validateRoles(b.roles());
        Set<Long> userIds = validateUsers(b.users());
        validateRolePermissions(b.rolePermissions(), roleIds, permissionIds);
        validateUserRoles(b.userRoles(), userIds, roleIds);
        validateUnmanagedPermissions(b.unmanagedPermissions(), permissionKeys);
    }

    private Set<String> validatePermissions(List<CanonicalBaseline.PermissionSeed> permissions, Set<Long> ids) {
        Set<String> keys = new HashSet<>();
        for (CanonicalBaseline.PermissionSeed p : permissions) {
            if (p.key() == null || !p.key().matches("[A-Z_]+:[A-Z_]+")) throw new IllegalStateException("Invalid canonical permission key: " + p.key());
            if (!keys.add(p.key())) throw new IllegalStateException("Duplicate permission key: " + p.key());
            if (p.resource() == null || p.action() == null) throw new IllegalStateException("Permission resource/action required: " + p.key());
            if (p.id() == null || !ids.add(p.id())) throw new IllegalStateException("Duplicate permission id: " + p.id());
        }
        return keys;
    }

    private Set<Long> validateRoles(List<CanonicalBaseline.RoleSeed> roles) {
        Set<Long> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (CanonicalBaseline.RoleSeed r : roles) {
            if (r.id() == null || !ids.add(r.id())) throw new IllegalStateException("Duplicate role id: " + r.id());
            if (r.name() == null || r.name().isBlank()) throw new IllegalStateException("Role name required: " + r.id());
            // Two seeds with one name would merge into one role: last seed wins and the
            // earlier seed's grants are reconciled away.
            if (!names.add(r.name())) throw new IllegalStateException("Duplicate role name: " + r.name());
        }
        return ids;
    }

    private Set<Long> validateUsers(List<CanonicalBaseline.UserSeed> users) {
        Set<Long> ids = new HashSet<>();
        Set<String> usernames = new HashSet<>();
        for (CanonicalBaseline.UserSeed u : users) {
            if (u.id() == null || !ids.add(u.id())) throw new IllegalStateException("Duplicate user id: " + u.id());
            if (u.username() == null || u.username().isBlank()) throw new IllegalStateException("Username required: " + u.id());
            if (!usernames.add(u.username())) throw new IllegalStateException("Duplicate username: " + u.username());
        }
        return ids;
    }

    private void validateRolePermissions(List<CanonicalBaseline.RolePermissionSeed> grants,
            Set<Long> roleIds, Set<Long> permissionIds) {
        if (grants == null) return;
        for (CanonicalBaseline.RolePermissionSeed rp : grants) {
            if (rp.roleId() == null || !roleIds.contains(rp.roleId())) {
                throw new IllegalStateException("rolePermissions references missing role id: " + rp.roleId());
            }
            if (rp.permissionId() == null || !permissionIds.contains(rp.permissionId())) {
                throw new IllegalStateException("rolePermissions references missing permission id: " + rp.permissionId());
            }
        }
    }

    private void validateUserRoles(List<CanonicalBaseline.UserRoleSeed> grants,
            Set<Long> userIds, Set<Long> roleIds) {
        if (grants == null) return;
        for (CanonicalBaseline.UserRoleSeed ur : grants) {
            if (ur.userId() == null || !userIds.contains(ur.userId())) {
                throw new IllegalStateException("userRoles references missing user id: " + ur.userId());
            }
            if (ur.roleId() == null || !roleIds.contains(ur.roleId())) {
                throw new IllegalStateException("userRoles references missing role id: " + ur.roleId());
            }
        }
    }

    private void validateUnmanagedPermissions(List<String> unmanagedPermissions, Set<String> permissionKeys) {
        if (unmanagedPermissions == null) return;
        Set<String> seen = new HashSet<>();
        for (String key : unmanagedPermissions) {
            if (key == null || !permissionKeys.contains(key)) {
                throw new IllegalStateException("unmanagedPermissions references missing permission key: " + key);
            }
            if (!seen.add(key)) throw new IllegalStateException("Duplicate unmanaged permission key: " + key);
        }
    }
}
