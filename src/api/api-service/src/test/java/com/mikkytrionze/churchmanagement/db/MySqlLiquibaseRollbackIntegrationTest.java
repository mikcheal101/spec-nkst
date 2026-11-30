package com.mikkytrionze.churchmanagement.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;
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

/**
 * Executes the appended 011/012 remediation changesets against real MySQL so
 * the dynamic index discovery, HALT preconditions, and rollback inverses are
 * verified rather than only parsed structurally.
 */
@Testcontainers
class MySqlLiquibaseRollbackIntegrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("liquibase_remediation_test")
            .withUsername("liquibase")
            .withPassword("liquibase");

    @Test
    void reconcile011DynamicallyDropsLegacyNameIndexAndRollbackRestoresIt() throws Exception {
        String url = isolatedDatabase();

        withLiquibase(url, "db/changelog/migration-test-churches.xml", liquibase -> {
            liquibase.update();

            assertThat(count(url, """
                    SELECT COUNT(DISTINCT s.index_name)
                    FROM information_schema.statistics s
                    WHERE s.table_schema = DATABASE()
                      AND s.table_name = 'churches'
                      AND s.non_unique = 0
                      AND s.column_name = 'name'
                      AND (SELECT COUNT(DISTINCT c.column_name)
                           FROM information_schema.statistics c
                           WHERE c.table_schema = s.table_schema
                             AND c.table_name = s.table_name
                             AND c.index_name = s.index_name) = 1
                    """)).isZero();
            assertThat(scalar(url, "SELECT index_name FROM liquibase_011_legacy_church_name_index"))
                    .isEqualTo("uk_legacy_global_church_name");

            liquibase.rollback(1, (String) null, new Contexts(), new LabelExpression());

            assertThat(count(url, """
                    SELECT COUNT(DISTINCT s.index_name)
                    FROM information_schema.statistics s
                    WHERE s.table_schema = DATABASE()
                      AND s.table_name = 'churches'
                      AND s.non_unique = 0
                      AND s.column_name = 'name'
                      AND (SELECT COUNT(DISTINCT c.column_name)
                           FROM information_schema.statistics c
                           WHERE c.table_schema = s.table_schema
                             AND c.table_name = s.table_name
                             AND c.index_name = s.index_name) = 1
                    """)).isEqualTo(1);
            assertThat(tableExists(url, "liquibase_011_legacy_church_name_index")).isFalse();
        });
    }

    @Test
    void reconcile011HaltsWhenNoLegacyNameIndexExists() throws Exception {
        String url = isolatedDatabase();

        assertThatThrownBy(() -> withLiquibase(url,
                "db/changelog/migration-test-churches-no-legacy.xml", Liquibase::update))
                .isInstanceOf(Exception.class)
                .hasMessageContaining("Precondition failed");
    }

    @Test
    void reconcile011HaltsWhenMultipleLegacyNameIndexesExist() throws Exception {
        String url = isolatedDatabase();

        assertThatThrownBy(() -> withLiquibase(url,
                "db/changelog/migration-test-churches-multiple-legacy.xml", Liquibase::update))
                .isInstanceOf(Exception.class)
                .hasMessageContaining("Precondition failed");
    }

    @Test
    void assignment012SoftDeleteKeyRollsBackToLegacyExpression() throws Exception {
        String url = isolatedDatabase();

        withLiquibase(url, "db/changelog/migration-test-assignments.xml", liquibase -> {
            liquibase.update();
            assertThat(assignmentKeyExpression(url)).contains("deleted").contains("false");

            liquibase.rollback(1, (String) null, new Contexts(), new LabelExpression());

            assertThat(assignmentKeyExpression(url)).doesNotContain("deleted").contains("status");
        });
    }

    private String assignmentKeyExpression(String url) throws Exception {
        return assignmentKeyDdl(url).lines()
                .filter(line -> line.contains("active_assignee_key") && line.contains("GENERATED ALWAYS"))
                .findFirst().orElseThrow();
    }

    private String assignmentKeyDdl(String url) throws Exception {
        try (Connection connection = DriverManager.getConnection(url, "root", MYSQL.getPassword());
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SHOW CREATE TABLE subchurch_admin_assignments")) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getString(2);
        }
    }

    private boolean tableExists(String url, String tableName) throws Exception {
        try (Connection connection = DriverManager.getConnection(url, "root", MYSQL.getPassword());
             ResultSet resultSet = connection.getMetaData().getTables(
                     null, null, tableName, new String[]{"TABLE"})) {
            return resultSet.next();
        }
    }

    private String isolatedDatabase() throws Exception {
        String databaseName = "liq_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = adminConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + databaseName);
        }
        String jdbcUrl = rootJdbcUrl();
        return jdbcUrl.substring(0, jdbcUrl.lastIndexOf('/') + 1) + databaseName;
    }

    private Connection adminConnection() throws Exception {
        return DriverManager.getConnection(rootJdbcUrl(), "root", MYSQL.getPassword());
    }

    private String rootJdbcUrl() {
        return MYSQL.getJdbcUrl().replace("user=" + MYSQL.getUsername(), "user=root");
    }

    private void withLiquibase(String url, String changelog, LiquibaseAction action) throws Exception {
        try (Connection connection = DriverManager.getConnection(url, "root", MYSQL.getPassword())) {
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            try (Liquibase liquibase = new Liquibase(
                    changelog, new ClassLoaderResourceAccessor(), database)) {
                action.execute(liquibase);
            }
        }
    }

    private int count(String url, String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(url, "root", MYSQL.getPassword());
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getInt(1);
        }
    }

    private String scalar(String url, String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(url, "root", MYSQL.getPassword());
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getString(1);
        }
    }

    @FunctionalInterface
    private interface LiquibaseAction {
        void execute(Liquibase liquibase) throws Exception;
    }
}
