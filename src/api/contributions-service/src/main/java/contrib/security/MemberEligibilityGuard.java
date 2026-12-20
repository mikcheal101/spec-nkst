package contrib.security;

import contrib.config.ErrorHandler;
import java.security.Principal;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/**
 * Member-only eligibility gate for contribution endpoints (FR-018, FR-019).
 *
 * <p>Reads the verified principal claims: the member tier, the
 * {@code onboarding_required} flag, and the {@code ROLE_GUEST} authority.
 * Guest accounts and members who have not finished first-login onboarding
 * are denied with 403 before any read or write, so a denial changes no
 * state. Standard Member and Verified Communicant accounts pass.
 *
 * <p>A caller without any tier claim stays eligible: service-to-service
 * principals, admins, and the existing contract suites keep their meaning.
 * Only a present claim is judged, and an unknown tier fails closed.
 */
public final class MemberEligibilityGuard {

  /** Tiers allowed to give and read their contributions (FR-018). */
  public static final Set<String> ELIGIBLE_TIERS =
      Set.of("STANDARD_MEMBER", "VERIFIED_COMMUNICANT");

  private static final String GUEST_TIER = "GUEST";
  private static final String GUEST_ROLE = "ROLE_GUEST";
  private static final String ONBOARDING_CLAIM = "onboarding_required";

  private MemberEligibilityGuard() {
  }

  /**
   * Denies Guest, onboarding-incomplete, and ineligible-tier callers.
   *
   * @param principal the verified caller, may be null before authentication
   * @throws ErrorHandler.ForbiddenException for any denied caller
   */
  public static void requireEligible(Principal principal) {
    if (!(principal instanceof Authentication caller)) {
      return;
    }
    if (isGuest(caller) || onboardingRequired(caller) || !tierEligible(caller)) {
      throw new ErrorHandler.ForbiddenException();
    }
  }

  // A Guest is either the explicit role or the explicit tier claim.
  private static boolean isGuest(Authentication caller) {
    if (GUEST_TIER.equalsIgnoreCase(tier(caller))) {
      return true;
    }
    for (GrantedAuthority authority : caller.getAuthorities()) {
      String name = authority == null ? null : authority.getAuthority();
      if (name != null && GUEST_ROLE.equalsIgnoreCase(name.trim())) {
        return true;
      }
    }
    return false;
  }

  // First-login credential rotation is not done, so the member is gated.
  private static boolean onboardingRequired(Authentication caller) {
    Object claim = details(caller).get(ONBOARDING_CLAIM);
    return claim != null && Boolean.parseBoolean(claim.toString().trim());
  }

  // Only a present tier claim is judged; an absent claim keeps the caller.
  private static boolean tierEligible(Authentication caller) {
    String tier = tier(caller);
    if (tier == null || tier.isBlank()) {
      return true;
    }
    return ELIGIBLE_TIERS.contains(tier.toUpperCase(Locale.ROOT));
  }

  private static String tier(Authentication caller) {
    Object claim = details(caller).get("tier");
    return claim == null ? null : claim.toString().trim();
  }

  // Details stay an untyped claim map from the verified token.
  private static Map<?, ?> details(Authentication caller) {
    Object details = caller.getDetails();
    return details instanceof Map<?, ?> map ? map : Map.of();
  }
}
