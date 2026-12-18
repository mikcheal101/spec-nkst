package com.mikkytrionze.announcement.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class ScopeService {

    private static final int MAX_DEPTH = 64;

    private final JdbcTemplate jdbc;
    private final ScopeClient scopeClient;

    public ScopeService(ObjectProvider<JdbcTemplate> provider,
                        ObjectProvider<ScopeClient> scopeClientProvider) {
        this.jdbc = provider.getIfAvailable();
        this.scopeClient = scopeClientProvider.getIfAvailable();
    }

    public boolean isSuperAdmin(Authentication auth) {
        if (auth == null) {
            return false;
        }
        Set<String> authorities = new java.util.HashSet<>();
        auth.getAuthorities().forEach(a -> authorities.add(canonical(a.getAuthority())));
        // One predicate across the module: a member-shaped principal is never a
        // platform super admin, even when it also carries the super-admin grant.
        boolean memberShaped = authorities.contains("MEMBER")
                || authorities.contains("MEMBER_BAPTISED")
                || authorities.contains("MEMBER_UNBAPTISED");
        return authorities.contains("SUPER_ADMIN") && !memberShaped;
    }

    private static String canonical(String authority) {
        if (authority == null) {
            return "";
        }
        String upper = authority.trim().toUpperCase(java.util.Locale.ROOT);
        return upper.startsWith("ROLE_") ? upper.substring(5) : upper;
    }

    /**
     * Resolves the same scope as api-service: explicit grants plus active sub-church assignments,
     * expanded to all descendants. When the announcement database does not hold identity tables
     * (the normal deployment), the authoritative scope is fetched from api-service.
     */
    public List<Long> scopedChurchIds(Authentication auth) {
        if (auth == null) return List.of();
        try {
            List<Long> local = localScopedChurchIds(auth);
            if (!local.isEmpty()) return local;
        } catch (Exception exception) {
            // Identity tables are shared only in some deployments; fall through to api-service.
        }
        if (scopeClient == null) return List.of();
        return scopeClient.scopedChurchIds();
    }

    public boolean canAccessChurch(Authentication auth, Long churchId) {
        if (isSuperAdmin(auth)) return true;
        if (churchId == null) return false;
        return scopedChurchIds(auth).contains(churchId);
    }

    private List<Long> localScopedChurchIds(Authentication auth) {
        if (jdbc == null) return List.of();
        Long userId = jdbc.query("select id from users where username = ?",
                ps -> ps.setString(1, auth.getName()), rs -> rs.next() ? rs.getLong(1) : null);
        if (userId == null) return List.of();
        Set<Long> roots = new LinkedHashSet<>();
        roots.addAll(jdbc.queryForList(
                "select church_id from user_church_scopes where user_id = ?", Long.class, userId));
        try {
            roots.addAll(jdbc.queryForList(
                    "select church_id from subchurch_admin_assignments "
                            + "where assignee_user_id = ? and status = 'ACTIVE'", Long.class, userId));
        } catch (Exception ignored) {
            // Older schema without the assignment table.
        }
        roots.remove(null);
        return List.copyOf(expandDescendants(roots));
    }

    private Set<Long> expandDescendants(Set<Long> roots) {
        Set<Long> scoped = new HashSet<>(roots);
        Set<Long> frontier = new HashSet<>(roots);
        int depth = 0;
        while (!frontier.isEmpty() && depth++ < MAX_DEPTH) {
            List<Long> children = jdbc.queryForList(
                    "select id from churches where church_id in (" + placeholders(frontier.size()) + ")",
                    Long.class, frontier.toArray());
            Set<Long> next = new HashSet<>();
            for (Long child : children) {
                if (child != null && scoped.add(child)) {
                    next.add(child);
                }
            }
            frontier = next;
        }
        return scoped;
    }

    private String placeholders(int count) {
        List<String> marks = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            marks.add("?");
        }
        return String.join(",", marks);
    }
}
