package ledger.security;

import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Fails runtime startup when the connected identity holds a grant the V7
 * migration cannot certify.
 *
 * <p>The production migration identity is schema-scoped, so it cannot read
 * {@code mysql.proxies_priv}, {@code mysql.procs_priv} or the global
 * privilege rows, and the V7 blocks skip (a recorded residual). The runtime
 * itself can always read its own grants through {@code SHOW GRANTS}, so this
 * guard closes that blind spot for the identity the service connects as: a
 * PROXY grant lets it act as another account (for example root), a
 * routine-level grant lets it run a DEFINER routine, and any global grant
 * other than {@code USAGE} (for example {@code EXECUTE ON *.*} or
 * {@code SELECT ON *.*}) reaches every schema and can read
 * {@code mysql.user}. It runs before the web server accepts traffic, so
 * enforcement is startup-only: a grant added after boot is not detected
 * until the next restart. Only direct grants of the fixed runtime accounts
 * are checked; role-held grants stay a DBA review.</p>
 */
@Component
public class RuntimeGrantGuard implements SmartInitializingSingleton {

  static final Set<String> RUNTIME_ACCOUNTS =
      Set.of("audit_app", "audit_writer", "audit_reader");

  private final JdbcTemplate jdbc;

  /**
   * Creates the guard.
   *
   * @param jdbc runtime data source
   */
  public RuntimeGrantGuard(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void afterSingletonsInstantiated() {
    String currentUser = jdbc.queryForObject("SELECT CURRENT_USER()", String.class);
    String account = currentUser == null ? "" : currentUser.split("@", 2)[0];
    if (!RUNTIME_ACCOUNTS.contains(account)) {
      return;
    }
    List<String> grants = jdbc.queryForList("SHOW GRANTS", String.class);
    for (String grant : grants) {
      if (isForbidden(grant)) {
        throw new IllegalStateException(
            "AUDIT_LEDGER_RUNTIME_GRANT_CHECK: proxy, routine or global grant on "
                + currentUser);
      }
    }
  }

  static boolean isForbidden(String grant) {
    return grant.contains("PROXY ON")
        || grant.contains(" ON PROCEDURE ")
        || grant.contains(" ON FUNCTION ")
        || isGlobalPrivilege(grant);
  }

  // A global grant (ON *.*) other than plain USAGE reaches every schema and is
  // uncertifiable by the schema-scoped V7 migration: EXECUTE can call a
  // root-DEFINER routine and SELECT reads mysql.user directly. USAGE is the
  // no-privilege row every account carries, so it must stay allowed.
  private static boolean isGlobalPrivilege(String grant) {
    int scope = grant.indexOf(" ON *.* ");
    return scope >= 0 && !"GRANT USAGE".equals(grant.substring(0, scope).trim());
  }
}
