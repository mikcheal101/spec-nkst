package contrib;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

// Baseline contract: a database whose schema already exists (the legacy
// migration outcome) is recorded as ran, never replayed.
@Testcontainers
class LiquibaseBaselineTest {

  @Container
  static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
      .withDatabaseName("contrib_baseline_test")
      .withUsername("root")
      .withPassword("test")
      .withCommand("--log-bin-trust-function-creators=1");

  @Test
  void existingSchemaIsMarkedRanInsteadOfReplayed() throws Exception {
    runUpdate();
    try (Connection connection = MYSQL.createConnection("");
        Statement statement = connection.createStatement()) {
      statement.execute("DROP TABLE DATABASECHANGELOG");
      statement.execute("DROP TABLE DATABASECHANGELOGLOCK");
    }
    // Second run sees the legacy tables/columns and must only record them.
    runUpdate();
    try (Connection connection = MYSQL.createConnection("")) {
      assertEquals(List.of(
          "001-baseline-legacy-contributions=MARK_RAN",
          "002-contribution-scope=MARK_RAN",
          "003-member-idempotency-and-gbp=MARK_RAN"), executed(connection));
    }
  }

  private List<String> executed(Connection connection) throws Exception {
    List<String> rows = new ArrayList<>();
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(
            "SELECT ID, EXECTYPE FROM DATABASECHANGELOG ORDER BY ORDEREXECUTED")) {
      while (result.next()) {
        rows.add(result.getString(1) + "=" + result.getString(2));
      }
    }
    return rows;
  }

  private void runUpdate() throws Exception {
    // Liquibase owns and closes the JDBC connection it is given.
    try (Connection connection = MYSQL.createConnection("")) {
      Database database = DatabaseFactory.getInstance()
          .findCorrectDatabaseImplementation(new JdbcConnection(connection));
      try (Liquibase liquibase = new Liquibase("db/changelog/db.changelog-master.yaml",
          new ClassLoaderResourceAccessor(), database)) {
        liquibase.update(new Contexts(), new LabelExpression());
      }
    }
  }
}
