package contrib.service;

import contrib.config.ErrorHandler;
import contrib.security.AuthorityReader;
import contrib.security.ScopeResolver;
import contrib.security.SuperAdminGrantStore;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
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
    Set<String> churches = AuthorityReader.churchesOf(authentication);
    Set<String> roles = AuthorityReader.rolesOf(authentication.getAuthorities());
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
    requireCaller(context);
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
    requireScopeMatch(context);
    return actor;
  }

  private static void requireCaller(CallerContext context) {
    if (context == null || context.caller() == null
        || context.caller().subject() == null
        || context.caller().subject().isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
  }

  private void requireScopeMatch(CallerContext context) {
    try {
      ScopeResolver.requireScopeMatch(context.caller(),
          String.valueOf(context.churchId()));
    } catch (ScopeResolver.ScopeDeniedException denied) {
      throw new ErrorHandler.ScopeDeniedException();
    }
  }

  // Documented test bearer tokens map to fixed caller contexts. The seam is
  // honoured only behind the TestTokens profile gate, like CallerBinding.
  private CallerContext testContext(String authorization) {
    if (!contrib.controller.CallerBinding.isTestTokensEnabled()) {
      return null;
    }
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

}
