package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import ledger.security.RuntimeGrantGuard;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

// The V7 migration cannot read mysql.proxies_priv / mysql.procs_priv when it
// runs as the schema-scoped migrator, so the runtime startup guard is the
// compensating control for the identity the service connects as.
class RuntimeGrantGuardTest {

  private final JdbcTemplate jdbc = mock(JdbcTemplate.class);

  @Test
  void nonRuntimeIdentityIsNotChecked() {
    when(jdbc.queryForObject("SELECT CURRENT_USER()", String.class)).thenReturn("root@%");

    assertDoesNotThrow(() -> guard().afterSingletonsInstantiated());
    verify(jdbc, never()).queryForList("SHOW GRANTS", String.class);
  }

  @Test
  void missingCurrentUserIsNotChecked() {
    when(jdbc.queryForObject("SELECT CURRENT_USER()", String.class)).thenReturn(null);

    assertDoesNotThrow(() -> guard().afterSingletonsInstantiated());
    verify(jdbc, never()).queryForList("SHOW GRANTS", String.class);
  }

  @Test
  void proxyGrantStopsStartup() {
    runtime("audit_app@%", List.of(
        "GRANT USAGE ON *.* TO `audit_app`@`%`",
        "GRANT PROXY ON `root`@`localhost` TO `audit_app`@`%` WITH GRANT OPTION"));

    IllegalStateException failure = assertThrows(IllegalStateException.class,
        () -> guard().afterSingletonsInstantiated());
    assertTrue(failure.getMessage().contains("AUDIT_LEDGER_RUNTIME_GRANT_CHECK"));
  }

  @Test
  void routineGrantStopsStartup() {
    runtime("audit_app@%", List.of(
        "GRANT EXECUTE ON PROCEDURE `audit_ledger`.`leak_credentials` "
            + "TO `audit_app`@`%`"));

    assertThrows(IllegalStateException.class, () -> guard().afterSingletonsInstantiated());
  }

  @Test
  void grantOnlyRoutineRowStopsStartup() {
    // REVOKE ALL PRIVILEGES leaves a Grant-only procs_priv row, which
    // SHOW GRANTS renders as USAGE ... ON PROCEDURE ... WITH GRANT OPTION.
    runtime("audit_app@%", List.of(
        "GRANT USAGE ON FUNCTION `audit_ledger`.`f` TO `audit_app`@`%` "
            + "WITH GRANT OPTION"));

    assertThrows(IllegalStateException.class, () -> guard().afterSingletonsInstantiated());
  }

  @Test
  void globalExecuteGrantStopsStartup() {
    // Global EXECUTE bypasses every schema-level revoke and can call a
    // root-DEFINER procedure.
    runtime("audit_app@%", List.of(
        "GRANT USAGE ON *.* TO `audit_app`@`%`",
        "GRANT EXECUTE ON *.* TO `audit_app`@`%`"));

    assertThrows(IllegalStateException.class, () -> guard().afterSingletonsInstantiated());
  }

  @Test
  void globalSelectGrantStopsStartup() {
    // Global SELECT reads mysql.user directly, no DEFINER routine needed.
    runtime("audit_app@%", List.of(
        "GRANT SELECT ON *.* TO `audit_app`@`%`"));

    assertThrows(IllegalStateException.class, () -> guard().afterSingletonsInstantiated());
  }

  @Test
  void globalUsageGrantPasses() {
    // USAGE is the no-privilege row every account carries, including the
    // legitimate runtime, so it must not trip the global check.
    runtime("audit_app@%", List.of(
        "GRANT USAGE ON *.* TO `audit_app`@`%`"));

    assertDoesNotThrow(() -> guard().afterSingletonsInstantiated());
  }

  @Test
  void everyRuntimeAccountIsChecked() {
    runtime("audit_reader@%", List.of(
        "GRANT PROXY ON ``@`` TO `audit_reader`@`%`"));

    assertThrows(IllegalStateException.class, () -> guard().afterSingletonsInstantiated());
  }

  @Test
  void schemaLevelExecuteAndTableGrantsPass() {
    runtime("audit_app@%", List.of(
        "GRANT USAGE ON *.* TO `audit_app`@`%`",
        "GRANT EXECUTE ON `audit_ledger`.* TO `audit_app`@`%`",
        "GRANT SELECT, INSERT ON `audit_ledger`.`audit_event` TO `audit_app`@`%`",
        "GRANT SELECT ON `audit_ledger`.`fallback_buffer` TO `audit_app`@`%`"));

    assertDoesNotThrow(() -> guard().afterSingletonsInstantiated());
  }

  private RuntimeGrantGuard guard() {
    return new RuntimeGrantGuard(jdbc);
  }

  private void runtime(String currentUser, List<String> grants) {
    when(jdbc.queryForObject("SELECT CURRENT_USER()", String.class)).thenReturn(currentUser);
    when(jdbc.queryForList("SHOW GRANTS", String.class)).thenReturn(grants);
  }
}
