package com.mikkytrionze.auth.integration;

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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Applies the full auth changelog to real MySQL so the additive 015/016/017 files are verified
 * in the engine that will run them, not just parsed.
 */
@Testcontainers
class CredentialSchemaMigrationTest {

    private static final String CHANGELOG = "db/changelog/db.changelog-master.xml";
    private static final String ROLLBACK_CHANGELOG = "db/changelog/credential-rollback-test.xml";
    private static final String LEGACY_AUDIT_READ_CHANGELOG = "db/changelog/legacy/023-audit-read-permission.xml";
    private static final List<String> ADDITIVE_COLUMNS = List.of(
            "full_name", "email", "phone_number", "must_change_password",
            "temporary_password_expires_at", "password_issued_at", "password_issued_by",
            "temporary_credential_consumed_at", "profile_completed_at", "profile_required",
            "credential_state_version");
    private static final List<String> ADDITIVE_INDEXES = List.of(
            "ux_users_email", "ux_users_phone_number", "ix_users_must_change_password",
            "ix_users_temporary_password_expires_at");
    private static final List<String> ADDITIVE_TABLES = List.of(
            "member_processed_events", "credential_backfill_state");

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("credential_schema_test")
            .withUsername("liquibase")
            .withPassword("liquibase")
            .withStartupTimeout(java.time.Duration.ofMinutes(5));

    @Test
    void fullChangelogAddsEverySchemaObjectAndStaysIdempotent() throws Exception {
        String url = isolatedDatabase();

        applyChangelog(url);
        applyChangelog(url);

        for (String column : ADDITIVE_COLUMNS) {
            assertThat(columnExists(url, "users", column)).as(column).isTrue();
        }
        for (String index : ADDITIVE_INDEXES) {
            assertThat(indexExists(url, "users", index)).as(index).isTrue();
        }
        for (String table : ADDITIVE_TABLES) {
            assertThat(tableExists(url, table)).as(table).isTrue();
        }
        assertThat(tableExists(url, "users")).isTrue();
    }

    @Test
    void preExistingAndOmittedRowsDefaultToUngated() throws Exception {
        String url = isolatedDatabase();
        applyChangelog(url);

        execute(url, """
                INSERT INTO users (username, password)
                VALUES ('legacy-member', 'legacy-hash')
                """);

        try (Connection connection = connection(url);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("""
                     SELECT must_change_password, profile_required, credential_state_version
                     FROM users WHERE username = 'legacy-member'
                     """)) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getBoolean("must_change_password")).isFalse();
            assertThat(rows.getBoolean("profile_required")).isFalse();
            assertThat(rows.getLong("credential_state_version")).isZero();
        }
    }

    @Test
    void rollbackDropsOnlyTheAdditiveObjects() throws Exception {
        String url = isolatedDatabase();
        withLiquibase(url, ROLLBACK_CHANGELOG, Liquibase::update);
        execute(url, """
                INSERT INTO users (username, password)
                VALUES ('legacy-member', 'legacy-hash')
                """);

        // 015 has 15 changeSets, 016 and 017 have one each.
        withLiquibase(url, ROLLBACK_CHANGELOG, liquibase -> liquibase.rollback(17, (String) null,
                new Contexts(), new LabelExpression()));

        for (String table : ADDITIVE_TABLES) {
            assertThat(tableExists(url, table)).as(table).isFalse();
        }
        for (String column : ADDITIVE_COLUMNS) {
            assertThat(columnExists(url, "users", column)).as(column).isFalse();
        }
        for (String index : ADDITIVE_INDEXES) {
            assertThat(indexExists(url, "users", index)).as(index).isFalse();
        }
        assertThat(tableExists(url, "users")).isTrue();
        assertThat(count(url, "SELECT COUNT(*) FROM users WHERE username = 'legacy-member'"))
                .isEqualTo(1);
    }

    @Test
    void repairResyncsPermissionsSequenceAfterTheRetired023Seed() throws Exception {
        String url = isolatedDatabase();
        applyChangelog(url);
        // Simulate a database that ran the retired 023 seed before this repair existed.
        execute(url, "DELETE FROM DATABASECHANGELOG WHERE ID = '024-repair-audit-read-permission'");
        withLiquibase(url, LEGACY_AUDIT_READ_CHANGELOG, Liquibase::update);

        // The old raw insert consumed AUTO_INCREMENT while the Hibernate sequence stayed at 1.
        execute(url, "UPDATE permissions_seq SET next_val = 1");

        long maxIdBefore = count(url, "SELECT MAX(id) FROM permissions");
        assertThat(maxIdBefore).isEqualTo(1);
        assertThat(count(url, "SELECT next_val FROM permissions_seq")).isEqualTo(maxIdBefore);

        applyChangelog(url);

        long maxId = count(url, "SELECT MAX(id) FROM permissions");
        assertThat(count(url, "SELECT next_val FROM permissions_seq")).isGreaterThan(maxId);
        assertThat(count(url, "SELECT COUNT(*) FROM permissions WHERE key_name = 'AUDIT:READ'"))
                .isEqualTo(1);
        assertThat(count(url,
                "SELECT COUNT(*) FROM DATABASECHANGELOG WHERE ID = '023-audit-read-permission'"))
                .isEqualTo(1);

        // Prove the pod would start: the next Hibernate table-generator allocation inserts.
        allocateAndInsertProbe(url);
        assertThat(count(url, "SELECT COUNT(*) FROM permissions WHERE name = 'REPAIR_PROBE'"))
                .isEqualTo(1);
    }

    private void allocateAndInsertProbe(String url) throws Exception {
        try (Connection connection = connection(url);
             Statement statement = connection.createStatement()) {
            long allocated;
            try (ResultSet rows = statement.executeQuery("SELECT next_val FROM permissions_seq FOR UPDATE")) {
                assertThat(rows.next()).isTrue();
                allocated = rows.getLong(1);
            }
            statement.executeUpdate("UPDATE permissions_seq SET next_val = next_val + 50");
            statement.executeUpdate("INSERT INTO permissions (id, name, created_at) VALUES ("
                    + allocated + ", 'REPAIR_PROBE', CURRENT_TIMESTAMP)");
        }
    }

    private void applyChangelog(String url) throws Exception {
        withLiquibase(url, CHANGELOG, Liquibase::update);
    }

    private void withLiquibase(String url, LiquibaseAction action) throws Exception {
        withLiquibase(url, CHANGELOG, action);
    }

    private void withLiquibase(String url, String changelog, LiquibaseAction action) throws Exception {
        try (Connection connection = connection(url)) {
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            try (Liquibase liquibase = new Liquibase(
                    changelog, new ClassLoaderResourceAccessor(), database)) {
                action.execute(liquibase);
            }
        }
    }

    private void execute(String url, String sql) throws Exception {
        try (Connection connection = connection(url);
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private boolean columnExists(String url, String table, String column) throws Exception {
        return count(url, """
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE()
                  AND table_name = '%s'
                  AND column_name = '%s'
                """.formatted(table, column)) > 0;
    }

    private boolean indexExists(String url, String table, String index) throws Exception {
        return count(url, """
                SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics
                WHERE table_schema = DATABASE()
                  AND table_name = '%s'
                  AND index_name = '%s'
                """.formatted(table, index)) > 0;
    }

    private boolean tableExists(String url, String table) throws Exception {
        return count(url, """
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE()
                  AND table_name = '%s'
                """.formatted(table)) > 0;
    }

    private long count(String url, String sql) throws Exception {
        try (Connection connection = connection(url);
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getLong(1);
        }
    }

    private Connection connection(String url) throws Exception {
        return DriverManager.getConnection(url, "root", MYSQL.getPassword());
    }

    private String isolatedDatabase() throws Exception {
        String databaseName = "cred_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = connection(rootJdbcUrl());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + databaseName);
        }
        return rootJdbcUrl().substring(0, rootJdbcUrl().lastIndexOf('/') + 1) + databaseName;
    }

    private String rootJdbcUrl() {
        return MYSQL.getJdbcUrl().replace("user=" + MYSQL.getUsername(), "user=root");
    }

    @FunctionalInterface
    private interface LiquibaseAction {
        void execute(Liquibase liquibase) throws Exception;
    }
}
