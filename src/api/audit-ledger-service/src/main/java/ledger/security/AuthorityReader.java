package ledger.security;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/** Reads verified church identifiers from caller authorities and details. */
public final class AuthorityReader {

  private static final String[] CHURCH_PREFIXES = {"ROLE_CHURCH_", "CHURCH_"};

  private AuthorityReader() {
  }

  /** Collects verified church identifiers from authorities and details. */
  public static Set<String> churchIdsOf(Authentication caller) {
    Set<String> churches = new HashSet<>();
    if (caller.getAuthorities() != null) {
      for (GrantedAuthority authority : caller.getAuthorities()) {
        addChurch(churches, churchOf(authority == null ? null : authority.getAuthority()));
      }
    }
    Object details = caller.getDetails();
    if (details instanceof Map<?, ?> map) {
      addDetailsChurches(churches, map);
    }
    return churches;
  }

  /** Strips the church prefix from one authority name. */
  public static String churchOf(String authority) {
    if (authority == null || authority.isBlank()) {
      return null;
    }
    String upper = authority.trim().toUpperCase();
    for (String prefix : CHURCH_PREFIXES) {
      if (upper.startsWith(prefix)) {
        return suffix(authority, prefix);
      }
    }
    return null;
  }

  private static String suffix(String authority, String prefix) {
    String church = authority.trim().substring(prefix.length()).trim();
    return church.isEmpty() ? null : church;
  }

  private static void addDetailsChurches(Set<String> churches, Map<?, ?> map) {
    Object many = map.get("churchIds");
    if (many instanceof Collection<?> items) {
      for (Object item : items) {
        addChurch(churches, item);
      }
    }
    for (String key : new String[] {"churchId", "church_id", "church"}) {
      addChurch(churches, map.get(key));
    }
  }

  private static void addChurch(Set<String> churches, Object value) {
    if (value != null && !value.toString().isBlank()) {
      churches.add(value.toString().trim());
    }
  }
}
