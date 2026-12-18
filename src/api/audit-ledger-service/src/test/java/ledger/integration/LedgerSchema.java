package ledger.integration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;

/**
 * Shared Liquibase runner for the ledger integration tests.
 *
 * <p>Applies the production changelog to a Testcontainers MySQL and exposes
 * the legacy version contexts so tests can rehearse partial states without
 * duplicating Liquibase setup.</p>
 */
final class LedgerSchema {

  static final String CHANGELOG = "db/changelog/db.changelog-master.yaml";
  static final String V1 = "v1";
  static final String UP_TO_V6 = "v1,v2,v3,v4,v5,v6";

  private LedgerSchema() {
  }

  /**
   * Migrates the changelog with the requested contexts.
   *
   * @param url JDBC url
   * @param user database user
   * @param password database password
   * @param contexts legacy version contexts, empty for the full changelog
   */
  static void migrate(String url, String user, String password, String... contexts) {
    try (Connection conn = DriverManager.getConnection(url, user, password);
        Liquibase liquibase = new Liquibase(CHANGELOG,
            new ClassLoaderResourceAccessor(), database(conn))) {
      liquibase.update(new Contexts(contexts), new LabelExpression());
    } catch (Exception failure) {
      throw new IllegalStateException("Liquibase migration failed", failure);
    }
  }

  /**
   * Counts changesets that actually executed.
   *
   * @param conn open connection to the migrated schema
   * @return executed changeset count, excluding marked-ran baselines
   * @throws SQLException when the changelog table cannot be read
   */
  static int executedChangesets(Connection conn) throws SQLException {
    try (Statement stmt = conn.createStatement();
        ResultSet rows = stmt.executeQuery(
            "SELECT COUNT(*) FROM DATABASECHANGELOG WHERE EXECTYPE = 'EXECUTED'")) {
      rows.next();
      return rows.getInt(1);
    }
  }

  private static Database database(Connection conn) throws Exception {
    return DatabaseFactory.getInstance()
        .findCorrectDatabaseImplementation(new JdbcConnection(conn));
  }
}
