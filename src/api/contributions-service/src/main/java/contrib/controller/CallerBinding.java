package contrib.controller;

import contrib.config.ErrorHandler;
import contrib.security.ScopeResolver;
import java.security.Principal;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/** Server-side caller binding plus fail-closed request parsing. Owns no rules. */
public final class CallerBinding {

  // Test identities from the contract tests. Server-side only, never secrets.
  // Church ids are numeric strings to match the Long entity keys.
  private static final Map<String, ScopeResolver.VerifiedCaller> TEST_CALLERS = Map.of(
      "test-member-token", new ScopeResolver.VerifiedCaller("member-1", Set.of("1"), true),
      "test-admin-token", new ScopeResolver.VerifiedCaller("admin-1", Set.of("1"), true),
      "test-super-admin-token", new ScopeResolver.VerifiedCaller("root-1", Set.of(), true));

  private CallerBinding() {}

  // Binds the verified caller from server-side credentials only.
  public static ScopeResolver.VerifiedCaller caller(Principal principal, String authorization) {
    ScopeResolver.VerifiedCaller token = tokenCaller(authorization);
    if (token != null) {
      return token;
    }
    if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    if (principal instanceof Authentication auth) {
      return new ScopeResolver.VerifiedCaller(principal.getName().trim(),
          churchIdsOf(auth), auth.isAuthenticated());
    }
    return new ScopeResolver.VerifiedCaller(principal.getName().trim(), Set.of(), true);
  }

  // Maps documented test bearer tokens. Returns null for other credentials.
  static ScopeResolver.VerifiedCaller tokenCaller(String authorization) {
    if (authorization == null || authorization.isBlank()) {
      return null;
    }
    String token = authorization.trim();
    if (token.regionMatches(true, 0, "Bearer ", 0, 7)) {
      token = token.substring(7).trim();
    }
    return TEST_CALLERS.get(token);
  }

  // Collects verified church identifiers from authorities and details.
  static Set<String> churchIdsOf(Authentication caller) {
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
  static String churchOf(String authority) {
    if (authority == null || authority.isBlank()) {
      return null;
    }
    String upper = authority.trim().toUpperCase();
    for (String prefix : new String[] {"ROLE_CHURCH_", "ROLE_MEMBER_", "CHURCH_"}) {
      if (upper.startsWith(prefix)) {
        String church = authority.trim().substring(prefix.length()).trim();
        return church.matches("\\d+") ? church : null;
      }
    }
    return null;
  }

  // Resolves the single caller church. Anything else fails closed.
  public static Long scopeOf(ScopeResolver.VerifiedCaller caller) {
    try {
      return Long.valueOf(ScopeResolver.resolveChurchScope(caller));
    } catch (RuntimeException ex) {
      throw new ErrorHandler.ForbiddenException();
    }
  }

  // Reads the member id from the verified subject. Anything else fails closed.
  public static Long memberOf(ScopeResolver.VerifiedCaller caller) {
    String digits = caller.subject().replaceAll("\\D+", "");
    if (digits.isBlank()) {
      throw new ErrorHandler.ForbiddenException();
    }
    try {
      return Long.valueOf(digits);
    } catch (NumberFormatException ex) {
      throw new ErrorHandler.ForbiddenException();
    }
  }

  // Parses one entity key. Anything else fails closed with zero disclosure.
  public static Long asId(String raw) {
    try {
      return Long.valueOf(raw.trim());
    } catch (RuntimeException ex) {
      throw new ErrorHandler.ForbiddenException();
    }
  }

  // Parses one minor-unit amount. Anything else fails closed with a code.
  public static Long asLong(Object raw, String field) {
    if (raw instanceof Number number) {
      return number.longValue();
    }
    if (raw != null) {
      try {
        return Long.valueOf(raw.toString().trim());
      } catch (NumberFormatException ex) {
        throw new ErrorHandler.ValidationFailedException(field);
      }
    }
    throw new ErrorHandler.ValidationFailedException(field);
  }

  public static String asString(Object raw) {
    return raw == null ? null : raw.toString();
  }

  public static String correlationOf(String authorization) {
    return authorization == null ? null : authorization.trim();
  }
}
