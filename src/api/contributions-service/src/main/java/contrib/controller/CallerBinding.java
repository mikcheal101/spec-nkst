package contrib.controller;

import contrib.config.ErrorHandler;
import contrib.config.ExceptionScrubber;
import contrib.domain.ContributionChannel;
import contrib.security.AuthorityReader;
import contrib.security.ScopeResolver;
import java.security.Principal;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.Authentication;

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
  // contrib.auth.test-tokens-enabled is true AND an explicit non-production
  // profile (e2e or test) is active. Default false, and no profile means
  // inert even when the property is true, so a shipped deployment never
  // accepts the documented test tokens.
  @Configuration
  @Profile("e2e | test")
  @ConditionalOnProperty(prefix = "contrib.auth", name = "test-tokens-enabled",
      havingValue = "true", matchIfMissing = false)
  public static class TestTokens {
    public TestTokens() {
      setTestTokensEnabled(true);
    }
  }

  // Fail-fast guard: a production profile never starts with the seam enabled.
  @Configuration
  @Profile("prod | production")
  @ConditionalOnProperty(prefix = "contrib.auth", name = "test-tokens-enabled",
      havingValue = "true", matchIfMissing = false)
  public static class ProductionTokenGuard implements InitializingBean {
    @Override
    public void afterPropertiesSet() {
      throw new IllegalStateException(
          "contrib.auth.test-tokens-enabled is forbidden in production");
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
    return AuthorityReader.churchesOf(caller);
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

  // Parses the requested contribution channel; absent means hosted checkout.
  public static ContributionChannel asChannel(Object raw) {
    String channel = asString(raw);
    if (channel == null || channel.isBlank()) {
      return ContributionChannel.PAYSTACK_CHECKOUT;
    }
    try {
      return ContributionChannel.valueOf(channel.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException("channel");
    }
  }

  // Never derives correlation from Authorization. Accepts only a
  // clean X-Correlation-Id value; anything else mints a server id.
  public static String correlationOf(String correlationId) {
    String safe = ExceptionScrubber.safeCorrelationId(correlationId);
    return "unknown".equals(safe) ? UUID.randomUUID().toString() : safe;
  }
}
