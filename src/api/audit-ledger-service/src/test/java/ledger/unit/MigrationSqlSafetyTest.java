package ledger.unit;

import static java.util.Objects.requireNonNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

// Static guarantees over the Liquibase changelog: a trigger is never dropped
// without an immediate guarded create, the security changesets always run,
// and the V7 procedure keeps its schema-scoped contract with the complete
// deny list.
class MigrationSqlSafetyTest {

  static final String CHANGELOG = "db/changelog/db.changelog-master.yaml";
  static final String V7_PROCEDURE =
      "db/changelog/sql/v7-revoke-schema-procedure-create.sql";
  static final List<String> DENIED = List.of(
      "ALTER", "ALTER ROUTINE", "CREATE", "CREATE ROUTINE",
      "CREATE TEMPORARY TABLES", "CREATE VIEW", "DELETE", "DROP", "EVENT",
      "EXECUTE", "INDEX", "LOCK TABLES", "REFERENCES", "SHOW VIEW",
      "TRIGGER", "UPDATE");

  @Test
  void everyTriggerDropIsGuardedAndImmediatelyRecreated() throws Exception {
    String changelog = resource(CHANGELOG);
    for (String block : changelog.split("- changeSet:")) {
      Matcher drop = Pattern.compile(
          "sql/(v[26])-trigger-no-(update|delete)-drop\\.sql").matcher(block);
      boolean hasDrop = false;
      while (drop.find()) {
        hasDrop = true;
        int create = block.indexOf("sql/" + drop.group(1)
            + "-trigger-no-" + drop.group(2) + "-create.sql", drop.end());
        assertTrue(create > drop.end(), "trigger drop without immediate create");
      }
      if (hasDrop) {
        assertTrue(block.contains("sqlCheck"), "trigger drop without a guard");
        assertTrue(block.contains("onFail: MARK_RAN"), "trigger drop is not re-runnable");
      }
    }
  }

  @Test
  void securityChangesetsAlwaysRun() throws Exception {
    String changelog = resource(CHANGELOG);
    for (String id : List.of("005-revoke-ddl-from-app-roles",
        "006-immutability-triggers-no-update",
        "006-immutability-triggers-no-delete",
        "007-runtime-least-privilege")) {
      assertTrue(changeset(changelog, id).contains("runAlways: true"),
          id + " must re-assert its controls on every migration");
    }
  }

  @Test
  void v7ProcedureIsSchemaScopedAndCoversTheCompleteDenyList() throws Exception {
    String sql = resource(V7_PROCEDURE);

    assertTrue(sql.contains("SQL SECURITY INVOKER"), "no definer-privilege gadget");
    assertTrue(sql.contains("v_db IS NULL"), "NULL DATABASE() must be loud");
    assertTrue(sql.contains("REPLACE(v_db, '`', '``')"), "identifier is escaped");
    assertTrue(sql.contains("GRANT ") && sql.contains("REVOKE "),
        "blind grant-then-revoke pairs");
    for (String privilege : DENIED) {
      assertTrue(sql.contains("'" + privilege + "'"), "missing deny: " + privilege);
    }
  }

  static String changeset(String changelog, String id) {
    int start = changelog.indexOf("id: " + id);
    assertTrue(start >= 0, "missing changeset " + id);
    int next = changelog.indexOf("- changeSet:", start + 1);
    return next < 0 ? changelog.substring(start) : changelog.substring(start, next);
  }

  static String resource(String path) throws Exception {
    try (InputStream in = requireNonNull(
        MigrationSqlSafetyTest.class.getResourceAsStream("/" + path),
        "resource on the test classpath: " + path)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
