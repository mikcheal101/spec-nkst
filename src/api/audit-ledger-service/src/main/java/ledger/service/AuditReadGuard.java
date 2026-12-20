package ledger.service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import ledger.config.ErrorHandler;
import ledger.security.ScopeResolver;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/**
 * Guards read calls before any query runs. It requires the audit read
 * authority, resolves the verified subject and church subtree, and parses
 * church and event identifiers. Every failure denies closed with an exact
 * error and zero side effects.
 */
public final class AuditReadGuard {

  /** Canonical audit read authority. It grants read and view only. */
  public static final String AUDIT_READ = "AUDIT:READ";

  private AuditReadGuard() {
  }

  /** Requires the audit read authority, or denies with a fixed 403. */
  public static void requireAuditRead(Authentication caller) {
    if (caller == null || caller.getAuthorities() == null) {
      throw new ErrorHandler.ForbiddenException();
    }
    for (GrantedAuthority authority : caller.getAuthorities()) {
      if (isAuditRead(authority)) {
        return;
      }
    }
    throw new ErrorHandler.ForbiddenException();
  }

  private static boolean isAuditRead(GrantedAuthority authority) {
    if (authority == null) {
      return false;
    }
    String name = authority.getAuthority();
    return name != null && AUDIT_READ.equalsIgnoreCase(name.trim());
  }

  /** Resolves the verified church subtree bound to one subject, or denies. */
  public static ScopeResolver.VerifiedCaller verifiedSubtree(
      ScopeResolver.VerifiedCaller caller) {
    String subject = verifiedSubject(caller);
    try {
      Set<String> subtree = ScopeResolver.resolveChurchSubtree(caller);
      for (String church : subtree) {
        churchNumber(church);
      }
      return new ScopeResolver.VerifiedCaller(subject, subtree, true);
    } catch (ScopeResolver.ScopeDeniedException denied) {
      throw new ErrorHandler.ScopeDeniedException();
    }
  }

  /** Resolves the verified subject, or denies when identity is missing. */
  public static String verifiedSubject(ScopeResolver.VerifiedCaller caller) {
    return subjectOf(caller == null ? null : caller.subject());
  }

  /** Builds an unverified caller for raw subjects. Scope checks deny it later. */
  public static ScopeResolver.VerifiedCaller unverified(String subject) {
    return new ScopeResolver.VerifiedCaller(subjectOf(subject), Set.of(), false);
  }

  /** Resolves one church scope from a verified caller, or denies. */
  public static String scopeOf(ScopeResolver.VerifiedCaller caller) {
    try {
      return ScopeResolver.resolveChurchScope(caller);
    } catch (ScopeResolver.ScopeDeniedException denied) {
      throw new ErrorHandler.ScopeDeniedException();
    }
  }

  /** Binds one subject to one church. It denies non-numeric church values. */
  public static ScopeResolver.VerifiedCaller singleChurch(String subject, String church) {
    churchNumber(church);
    return new ScopeResolver.VerifiedCaller(subject, Set.of(church.trim()), true);
  }

  /** Reads the requested church from query filters. Null means no request. */
  public static String requestedChurch(Map<String, String> query) {
    for (String key : new String[] {"church_id", "churchId", "church"}) {
      String raw = query.get(key);
      if (raw != null && !raw.isBlank()) {
        return raw.trim();
      }
    }
    return null;
  }

  /** Trims one subject, or denies when it is missing. */
  public static String subjectOf(String subject) {
    if (subject == null || subject.isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    return subject.trim();
  }

  /** Parses one numeric church identifier, or denies with scope semantics. */
  public static long churchNumber(String church) {
    try {
      return Long.parseLong(church);
    } catch (NumberFormatException ex) {
      throw new ErrorHandler.ScopeDeniedException();
    }
  }

  /** Parses one event UUID, or fails validation with an exact field error. */
  public static UUID eventUuid(String eventId) {
    if (eventId == null || eventId.isBlank()) {
      throw new ErrorHandler.ValidationFailedException("eventId");
    }
    try {
      return UUID.fromString(eventId.trim());
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException("eventId");
    }
  }
}
