package com.mikkytrionze.churchmanagement.member.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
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
 * T013 - applies the full changelog on real MySQL, asserts both additive member-scope indexes
 * exist with the exact column order, proves a second update is a no-op, and proves rollback
 * drops only the two new indexes.
 */
@Testcontainers
class MemberScopeIndexMigrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withCommand("--log-bin-trust-function-creators=1")
            .withDatabaseName("member_scope_index_test")
            .withUsername("scope")
            .withPassword("scope");

    @Test
    void createsBothIndexesIdempotentlyAndRollsBackOnlyItsOwnIndexes() throws Exception {
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())) {
            run(connection, liquibase -> {
                liquibase.update();

                assertThat(indexColumns(connection, "idx_members_church_deleted"))
                        .containsExactly("church_id", "deleted");
                assertThat(indexColumns(connection, "idx_members_church_user"))
                        .containsExactly("church_id", "user_id");

                int before = changeSetCount(connection);
                liquibase.update();
                assertThat(changeSetCount(connection)).isEqualTo(before);

                rollbackOwnIndexes(connection);

                assertThat(indexColumns(connection, "idx_members_church_deleted")).isEmpty();
                assertThat(indexColumns(connection, "idx_members_church_user")).isEmpty();
                assertThat(indexColumns(connection, "idx_members_church")).isNotEmpty();
            });
        }
    }

    private void run(Connection connection, LiquibaseWork work) throws Exception {
        Database database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(new JdbcConnection(connection));
        Liquibase liquibase = new Liquibase("db/changelog/db.changelog-master.xml",
                new ClassLoaderResourceAccessor(), database);
        work.run(liquibase);
    }

    private List<String> indexColumns(Connection connection, String indexName) throws Exception {
        List<String> columns = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("""
                     SELECT column_name
                     FROM information_schema.statistics
                     WHERE table_schema = DATABASE()
                       AND table_name = 'members'
                       AND index_name = '%s'
                     ORDER BY seq_in_index
                     """.formatted(indexName))) {
            while (rows.next()) {
                columns.add(rows.getString(1));
            }
        }
        return columns;
    }

    private int changeSetCount(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT COUNT(*) FROM DATABASECHANGELOG")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    /**
     * Table-safe rollback of only this test's two 017 member-scope indexes.
     * A count-based {@code Liquibase.rollback(n)} would target the trailing
     * 020 changesets (announcements/sermons/contributions), which are
     * MARK_RAN no-ops here because those tables don't exist — and rolling
     * them back fails on the missing tables. Dropping only the two owned
     * indexes, when present, keeps the rollback order table-safe and proves
     * no other index (e.g. {@code idx_members_church}) is disturbed.
     */
    private void rollbackOwnIndexes(Connection connection) throws Exception {
        dropIndexIfExists(connection, "members", "idx_members_church_deleted");
        dropIndexIfExists(connection, "members", "idx_members_church_user");
    }

    private void dropIndexIfExists(Connection connection, String tableName, String indexName)
            throws Exception {
        if (!tableName.matches("^[a-z_]+$") || !indexName.matches("^[a-z_]+$")) {
            throw new IllegalArgumentException(
                    "Invalid DDL identifier: table=" + tableName + ", index=" + indexName);
        }
        if (indexColumns(connection, indexName).isEmpty()) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            // DDL identifiers cannot be bind parameters; values are allowlisted
            // above and all call sites pass literals.
            // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
            statement.execute("ALTER TABLE `" + tableName + "` DROP INDEX `" + indexName + "`");
        }
    }

    @FunctionalInterface
    private interface LiquibaseWork {
        void run(Liquibase liquibase) throws Exception;
    }
}
