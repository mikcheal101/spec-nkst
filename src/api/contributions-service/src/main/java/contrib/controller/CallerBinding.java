package contrib.controller;

import contrib.config.ErrorHandler;
import contrib.config.ExceptionScrubber;
import contrib.security.ScopeResolver;
import java.security.Principal;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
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

  // Canonical member subjects: a bare numeric id or member-<id>. Anything
  // else fails closed so digit-stripping can never alias two identities.
  private static final Pattern MEMBER_SUBJECT = Pattern.compile("^(?:member-)?(\\d{1,19})$");

  // Contract-test token seam. Off by default; the TestTokens profile gate
  // flips it on. Unknown tokens then fail closed with 401 downstream.
  private static volatile boolean testTokensEnabled = false;

  private CallerBinding() {}

  /** Flips the contract-test token seam. Wired by TestTokens only. */
  public static void setTestTokensEnabled(boolean enabled) {
    testTokensEnabled = enabled;
  }

  public static boolean isTestTokensEnabled() {
    return testTokensEnabled;
  }

  // Test profile gate: contract tokens resolve only when the property
  // contrib.auth.test-tokens-enabled is true. Default false.
  @Configuration
  @ConditionalOnProperty(prefix = "contrib.auth", name = "test-tokens-enabled",
      havingValue = "true", matchIfMissing = false)
  public static class TestTokens {
    public TestTokens() {
      setTestTokensEnabled(true);
    }
  }

  // Binds the verified caller from server-side credentials only.
  public static ScopeResolver.VerifiedCaller caller(Principal principal, String authorization) {
    ScopeResolver.VerifiedCaller token = testCaller(authorization);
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

  // Test seam: documented bearer tokens resolve only when the
  // profile gate is on. Unknown tokens return null and fail closed.
  static ScopeResolver.VerifiedCaller testCaller(String authorization) {
    if (!testTokensEnabled) {
      return null;
    }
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

  // Reads the member id from a canonical subject only. Digit
  // fragments never match, so "a1b2" fails closed instead of aliasing 12.
  public static Long memberOf(ScopeResolver.VerifiedCaller caller) {
    if (caller == null || caller.subject() == null) {
      throw new ErrorHandler.ForbiddenException();
    }
    var match = MEMBER_SUBJECT.matcher(caller.subject().trim());
    if (!match.matches()) {
      throw new ErrorHandler.ForbiddenException();
    }
    try {
      return Long.valueOf(match.group(1));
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

  // Never derives correlation from Authorization. Accepts only a
  // clean X-Correlation-Id value; anything else mints a server id.
  public static String correlationOf(String correlationId) {
    String safe = ExceptionScrubber.safeCorrelationId(correlationId);
    return "unknown".equals(safe) ? UUID.randomUUID().toString() : safe;
  }
}
