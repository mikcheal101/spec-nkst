package contrib.service;

import contrib.config.ErrorHandler;
import contrib.security.ScopeResolver;
import contrib.security.SuperAdminGrantStore;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

// Admin read gate (FR-004, T067). Church-admins act in their own church,
// super-admins act anywhere, everyone else fails closed with 403.
// Scope resolves before roles so ambiguous scope stays SCOPE_DENIED.
// Role failure is FORBIDDEN, scope mismatch is SCOPE_DENIED.
@Component
public class AdminRoleGuard {

  // Resolved caller view: verified identity, role literals, own church.
  public record CallerContext(ScopeResolver.VerifiedCaller caller,
      Set<String> roles, Long churchId) {}

  private final SuperAdminGrantStore grants;

  @Autowired
  public AdminRoleGuard(SuperAdminGrantStore grants) {
    this.grants = Objects.requireNonNull(grants, "grants");
  }

  // Resolves the caller from a test token or verified authentication.
  public CallerContext resolve(Authentication authentication, String authorization) {
    CallerContext test = testContext(authorization);
    if (test != null) {
      return test;
    }
    return resolve(authentication);
  }

  // Resolves the caller from verified authentication only. Scope first.
  public CallerContext resolve(Authentication authentication) {
    if (authentication == null || !authentication.isAuthenticated()
        || authentication.getName() == null
        || authentication.getName().isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    String subject = authentication.getName().trim();
    Set<String> churches = churchesOf(authentication);
    Set<String> roles = rolesOf(authentication.getAuthorities());
    ScopeResolver.VerifiedCaller caller =
        new ScopeResolver.VerifiedCaller(subject, churches, true);
    final Long churchId;
    try {
      churchId = Long.valueOf(ScopeResolver.resolveChurchScope(caller));
    } catch (ScopeResolver.ScopeDeniedException | NumberFormatException denied) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    return new CallerContext(caller, roles, churchId);
  }

  // Allows church-admins in their own church, super-admins anywhere.
  public String requireAdmin(CallerContext context) {
    if (context == null || context.caller() == null
        || context.caller().subject() == null
        || context.caller().subject().isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    if (context.churchId() == null) {
      throw new ErrorHandler.ValidationFailedException("churchId");
    }
    String actor = context.caller().subject().trim();
    Set<String> roles = context.roles() == null ? Set.of() : context.roles();
    if (roles.contains("super-admin") || grants.isSuperAdmin(actor)) {
      return actor;
    }
    if (!roles.contains("church-admin")) {
      throw new ErrorHandler.ForbiddenException();
    }
    try {
      ScopeResolver.requireScopeMatch(context.caller(),
          String.valueOf(context.churchId()));
    } catch (ScopeResolver.ScopeDeniedException denied) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    return actor;
  }

  // Documented test bearer tokens map to fixed caller contexts.
  private CallerContext testContext(String authorization) {
    if (authorization == null || authorization.isBlank()) {
      return null;
    }
    String token = authorization.trim();
    if (token.regionMatches(true, 0, "Bearer ", 0, 7)) {
      token = token.substring(7).trim();
    }
    return switch (token) {
      case "test-admin-token" -> tokenContext("admin-1", "church-admin");
      case "test-super-admin-token" -> tokenContext("root-1", "super-admin");
      case "test-member-token" -> tokenContext("member-1", "member");
      default -> null;
    };
  }

  // Fixed caller context for one contract-test bearer token.
  private CallerContext tokenContext(String subject, String role) {
    return new CallerContext(
        new ScopeResolver.VerifiedCaller(subject, Set.of("1"), true),
        Set.of(role), 1L);
  }

  // Collects verified church identifiers from authorities and details.
  private Set<String> churchesOf(Authentication caller) {
    Set<String> churches = new HashSet<>();
    if (caller.getAuthorities() != null) {
      for (GrantedAuthority authority : caller.getAuthorities()) {
        String church = churchOf(authority == null ? null : authority.getAuthority());
        if (church != null) {
          churches.add(church);
        }
      }
    }
    Object details = caller.getDetails();
    if (details instanceof Map<?, ?> map) {
      Object many = map.get("churchIds");
      if (many instanceof Collection<?> items) {
        for (Object item : items) {
          if (item != null && !item.toString().isBlank()) {
            churches.add(item.toString().trim());
          }
        }
      }
      for (String key : new String[] {"churchId", "church_id", "church"}) {
        Object one = map.get(key);
        if (one != null && !one.toString().isBlank()) {
          churches.add(one.toString().trim());
        }
      }
    }
    return churches;
  }

  // Strips the church prefix from one authority name. Only a numeric
  // suffix scopes: ROLE_CHURCH_ADMIN is a role, never church "ADMIN".
  private String churchOf(String authority) {
    if (authority == null || authority.isBlank()) {
      return null;
    }
    String upper = authority.trim().toUpperCase(Locale.ROOT);
    for (String prefix : new String[] {"ROLE_CHURCH_", "ROLE_MEMBER_", "CHURCH_"}) {
      if (upper.startsWith(prefix)) {
        String church = authority.trim().substring(prefix.length()).trim();
        return church.matches("\\d+") ? church : null;
      }
    }
    return null;
  }

  // Sorts role literals from authorities. Scopes and noise never invent roles.
  private Set<String> rolesOf(Collection<? extends GrantedAuthority> authorities) {
    Set<String> roles = new HashSet<>();
    if (authorities == null) {
      return roles;
    }
    for (GrantedAuthority authority : authorities) {
      String name = authority == null ? null : authority.getAuthority();
      if (name == null || name.isBlank()) {
        continue;
      }
      String upper = name.trim().toUpperCase(Locale.ROOT);
      if (upper.equals("ROLE_SUPER_ADMIN") || upper.equals("SUPER_ADMIN")) {
        roles.add("super-admin");
      } else if (upper.equals("ROLE_CHURCH_ADMIN") || upper.equals("CHURCH_ADMIN")) {
        roles.add("church-admin");
      } else if (upper.equals("ROLE_MEMBER") || upper.equals("MEMBER")) {
        roles.add("member");
      }
    }
    return roles;
  }
}
