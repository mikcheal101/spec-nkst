package ledger.service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;
import ledger.config.ErrorHandler;

/**
 * Stores super-admin grants and checks each grant before a cross-church read.
 * A grant holds super-admin ID, church set, purpose, expiry date,
 * revocation flag, and issuer Hirekaan Micheal Hemen. Checks fail closed.
 */
public class SuperAdminGrantStore {

  /** Sole issuer allowed to sign a grant. */
  public static final String GRANT_ISSUER = "Hirekaan Micheal Hemen";

  /** Super-admin grant per FR-027. The store holds grants in memory only. */
  public record SuperAdminGrant(String superAdminId, Set<String> churchIds, String purpose,
      LocalDate expiryDate, boolean revoked, String issuer) {
    public SuperAdminGrant {
      churchIds = Set.copyOf(churchIds);
    }
  }

  private final ConcurrentMap<String, SuperAdminGrant> grants = new ConcurrentHashMap<>();

  /** Stores one grant after it passes shape checks. It never overwrites an active grant. */
  public void issueGrant(SuperAdminGrant grant) {
    if (grant == null || grant.churchIds() == null) {
      throw new ErrorHandler.ValidationFailedException("grant");
    }
    Set<String> churches = grant.churchIds().stream()
        .filter(c -> c != null && !c.isBlank()).map(String::trim).collect(Collectors.toSet());
    if (churches.isEmpty()) {
      throw new ErrorHandler.ValidationFailedException("grant");
    }
    if (!GRANT_ISSUER.equals(grant.issuer())) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    String key = grant.superAdminId() == null ? "" : grant.superAdminId().trim();
    if (grants.containsKey(key) && isActive(key)) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    grants.put(key, new SuperAdminGrant(grant.superAdminId(), churches, grant.purpose(),
        grant.expiryDate(), grant.revoked(), grant.issuer()));
  }

  /** Revokes the stored grant for one admin so a replacement may be issued. */
  public void revoke(String admin) {
    String key = admin == null ? "" : admin.trim();
    SuperAdminGrant existing = grants.get(key);
    if (existing == null) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    grants.put(key, new SuperAdminGrant(existing.superAdminId(), existing.churchIds(),
        existing.purpose(), existing.expiryDate(), true, existing.issuer()));
  }

  /** Returns the valid grant for one admin, or denies with 403 semantics. */
  public SuperAdminGrant requireGrant(String admin, Set<String> requested) {
    SuperAdminGrant grant = grants.get(admin);
    LocalDate today = LocalDate.now(ZoneOffset.UTC);
    String owner = grant == null || grant.superAdminId() == null ? ""
        : grant.superAdminId().trim();
    if (grant == null || !admin.equals(owner) || grant.churchIds() == null
        || grant.churchIds().isEmpty() || grant.purpose() == null
        || grant.purpose().isBlank() || grant.expiryDate() == null
        || grant.expiryDate().isBefore(today) || grant.revoked()
        || !GRANT_ISSUER.equals(grant.issuer())) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    if (requested != null && (requested.isEmpty() || !grant.churchIds()
        .containsAll(requested.stream().map(r -> r == null ? "" : r.trim()).toList()))) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    return grant;
  }

  /** Reports whether the stored grant still passes the read-time decision table. */
  private boolean isActive(String key) {
    try {
      requireGrant(key, null);
      return true;
    } catch (ErrorHandler.ScopeDeniedException denied) {
      return false;
    }
  }
}
