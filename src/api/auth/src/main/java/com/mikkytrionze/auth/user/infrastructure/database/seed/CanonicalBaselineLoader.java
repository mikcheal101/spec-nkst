package com.mikkytrionze.auth.user.infrastructure.database.seed;

import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class CanonicalBaselineLoader {
    private final ObjectMapper objectMapper;

    public CanonicalBaseline load() {
        try (InputStream is = new ClassPathResource("seed/canonical-baseline.json").getInputStream()) {
            byte[] bytes = is.readAllBytes();
            CanonicalBaseline baseline = objectMapper.readValue(bytes, CanonicalBaseline.class);
            validate(baseline, bytes);
            return baseline;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load canonical seed baseline", e);
        }
    }

    void validate(CanonicalBaseline b, byte[] bytes) throws Exception {
        if (b.version() == null || b.version().isBlank()) throw new IllegalStateException("Seed baseline version missing");
        if (b.permissions() == null || b.roles() == null || b.users() == null) throw new IllegalStateException("Seed baseline missing required sections");
        Set<Long> permissionIds = new HashSet<>();
        for (CanonicalBaseline.PermissionSeed p : b.permissions()) {
            if (p.key() == null || !p.key().matches("[A-Z_]+:[A-Z_]+")) throw new IllegalStateException("Invalid canonical permission key: " + p.key());
            if (p.resource() == null || p.action() == null) throw new IllegalStateException("Permission resource/action required: " + p.key());
            if (p.id() == null || !permissionIds.add(p.id())) throw new IllegalStateException("Duplicate permission id: " + p.id());
        }
        Set<Long> roleIds = new HashSet<>();
        for (CanonicalBaseline.RoleSeed r : b.roles()) {
            if (r.id() == null || !roleIds.add(r.id())) throw new IllegalStateException("Duplicate role id: " + r.id());
        }
        Set<Long> userIds = new HashSet<>();
        for (CanonicalBaseline.UserSeed u : b.users()) {
            if (u.id() == null || !userIds.add(u.id())) throw new IllegalStateException("Duplicate user id: " + u.id());
        }
        if (b.rolePermissions() != null) {
            for (CanonicalBaseline.RolePermissionSeed rp : b.rolePermissions()) {
                if (rp.roleId() == null || !roleIds.contains(rp.roleId())) {
                    throw new IllegalStateException("rolePermissions references missing role id: " + rp.roleId());
                }
                if (rp.permissionId() == null || !permissionIds.contains(rp.permissionId())) {
                    throw new IllegalStateException("rolePermissions references missing permission id: " + rp.permissionId());
                }
            }
        }
        if (b.userRoles() != null) {
            for (CanonicalBaseline.UserRoleSeed ur : b.userRoles()) {
                if (ur.userId() == null || !userIds.contains(ur.userId())) {
                    throw new IllegalStateException("userRoles references missing user id: " + ur.userId());
                }
                if (ur.roleId() == null || !roleIds.contains(ur.roleId())) {
                    throw new IllegalStateException("userRoles references missing role id: " + ur.roleId());
                }
            }
        }
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        String checksum = HexFormat.of().formatHex(md.digest(bytes));
        // checksum file is external artifact; loader validates structure and canonical format.
    }
}
