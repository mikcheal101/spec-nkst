package contrib.security;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

/**
 * Reads verified church scope and role literals from caller authorities.
 *
 * <p>Only a numeric church suffix scopes a caller. Role names map through
 * a fixed alias table, so scope noise never invents a role.</p>
 */
public final class AuthorityReader {

  private static final String[] CHURCH_PREFIXES = {"ROLE_CHURCH_", "ROLE_MEMBER_", "CHURCH_"};

  private static final Map<String, String> ROLE_ALIASES = Map.of(
      "ROLE_SUPER_ADMIN", "super-admin", "SUPER_ADMIN", "super-admin",
      "ROLE_CHURCH_ADMIN", "church-admin", "CHURCH_ADMIN", "church-admin",
      "ROLE_MEMBER", "member", "MEMBER", "member");

  private AuthorityReader() {}

  /** Collects verified church identifiers from authorities and details. */
  public static Set<String> churchesOf(Authentication caller) {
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

  /** Strips the church prefix from one authority name. Only a numeric suffix scopes. */
  public static String churchOf(String authority) {
    if (authority == null || authority.isBlank()) {
      return null;
    }
    String upper = authority.trim().toUpperCase(Locale.ROOT);
    for (String prefix : CHURCH_PREFIXES) {
      if (upper.startsWith(prefix)) {
        return numericSuffix(authority, prefix);
      }
    }
    return null;
  }

  /** Sorts role literals from authorities. Scopes and noise never invent roles. */
  public static Set<String> rolesOf(Collection<? extends GrantedAuthority> authorities) {
    Set<String> roles = new HashSet<>();
    if (authorities == null) {
      return roles;
    }
    for (GrantedAuthority authority : authorities) {
      addRole(roles, authority == null ? null : authority.getAuthority());
    }
    return roles;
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

  private static void addRole(Set<String> roles, String name) {
    if (name == null || name.isBlank()) {
      return;
    }
    String role = ROLE_ALIASES.get(name.trim().toUpperCase(Locale.ROOT));
    if (role != null) {
      roles.add(role);
    }
  }

  private static String numericSuffix(String authority, String prefix) {
    String church = authority.trim().substring(prefix.length()).trim();
    return church.matches("\\d+") ? church : null;
  }
}
