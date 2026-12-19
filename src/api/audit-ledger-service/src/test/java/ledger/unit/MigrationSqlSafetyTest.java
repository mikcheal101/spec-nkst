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

  @Test
  void schemaScopeAlsoDeniesSelectAndInsert() throws Exception {
    String sql = resource(V7_PROCEDURE);
    // Comments may name the rejected statement; only executable SQL matters.
    String code = sql.replaceAll("(?m)^\\s*--.*$", "");

    assertTrue(code.contains("WHEN 11 THEN 'INSERT'"), "schema scope must deny INSERT");
    assertTrue(code.contains("WHEN 14 THEN 'SELECT'"), "schema scope must deny SELECT");
    assertTrue(code.contains("v7_global_privs"),
        "global scope must enumerate the visible privileges by name");
    assertTrue(!code.contains("REVOKE ALL ON *.*"),
        "REVOKE ALL ON *.* would also drop the table-level grants");
    assertTrue(!code.contains("NOT IN ('USAGE', 'SELECT', 'INSERT')"),
        "no post-check may exempt global SELECT/INSERT");
  }

  @Test
  void v7RevokesGrantOptionAndDetectsItInEveryPostCheck() throws Exception {
    String code = resource(V7_PROCEDURE).replaceAll("(?m)^\\s*--.*$", "");

    assertTrue(code.contains("REVOKE GRANT OPTION ON "),
        "grant option must be revoked before the blind pair");
    assertTrue(code.contains("(PRIVILEGE_TYPE <> 'USAGE' OR IS_GRANTABLE = 'YES')"),
        "schema post-check must count USAGE when it carries grant option");
    assertTrue(code.contains("(u.PRIVILEGE_TYPE <> 'USAGE' OR u.IS_GRANTABLE = 'YES')"),
        "global check must see a grant-option-only account");
    assertTrue(code.contains(
            "(PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT') OR IS_GRANTABLE = 'YES')"),
        "table post-check must flag grant option on allowed privileges");
    assertTrue(code.contains(
            "AND (PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT') OR IS_GRANTABLE = 'YES')"),
        "column post-check must flag a column-only grant option");
  }

  @Test
  void revokeIfExistsChangesetsDeclareTheMysqlFloor() throws Exception {
    String changelog = resource(CHANGELOG);
    for (String id : List.of("005-revoke-ddl-from-app-roles",
        "007-runtime-least-privilege")) {
      String block = changeset(changelog, id);
      String code = block.replaceAll("(?m)^\\s*#.*$", "");
      // The dbms version attribute is not in the Liquibase 5 XSD and is
      // silently dropped, so only the numeric VERSION() check is enforceable.
      // The dbms TYPE gate is enforceable and must stay: MariaDB is
      // numerically newer but does not support MySQL-only syntax.
      assertTrue(code.contains("sqlCheck:"), id + " needs an enforceable precondition");
      assertTrue(code.contains("VERSION()"), id + " must check the server version");
      assertTrue(code.contains(">= 80030"), id + " needs the MySQL 8.0.30 floor");
      assertTrue(code.contains("dbms:") && code.contains("type: mysql"),
          id + " must gate on the MySQL DBMS type");
      assertTrue(!code.contains("version:"), id + " must not rely on the dropped dbms version");
      assertTrue(!code.contains("8.0.30+"), id + " must not rely on an unparsed version string");
    }
  }

  @Test
  void triggerCanonicalCheckComparesTheWholeBody() throws Exception {
    String changelog = resource(CHANGELOG);
    for (String id : List.of("006-immutability-triggers-no-update",
        "006-immutability-triggers-no-delete")) {
      String block = changeset(changelog, id);
      assertTrue(block.contains("REGEXP_REPLACE(ACTION_STATEMENT"),
          id + " must normalize the stored body");
      assertTrue(!block.contains("ACTION_STATEMENT LIKE"),
          id + " must not trust marker substrings");
    }
  }

  @Test
  void wrongShapeIndexDropAlwaysRuns() throws Exception {
    assertTrue(changeset(resource(CHANGELOG), "004a-prior-hash-unique-drop-wrong-shape")
        .contains("runAlways: true"));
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
