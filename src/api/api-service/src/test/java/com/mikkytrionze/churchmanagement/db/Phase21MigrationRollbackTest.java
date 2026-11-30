package com.mikkytrionze.churchmanagement.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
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

/** T165: forward, rollback, and re-apply behavior for the Phase 21 changesets on H2. */
class Phase21MigrationRollbackTest {

    private static final String CHANGELOG = "db/changelog/phase21-h2-harness.xml";

    @Test
    void forwardRollbackAndReapplyAreCleanOnH2() throws Exception {
        String url = "jdbc:h2:mem:phase21_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (Connection connection = DriverManager.getConnection(url, "sa", "")) {
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            Liquibase liquibase = new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database);

            liquibase.update(new Contexts(), new LabelExpression());
            assertForwardState(connection);

            liquibase.rollback(2, new Contexts(), new LabelExpression());
            assertLegacyState(connection);

            liquibase.update(2, new Contexts(), new LabelExpression());
            assertForwardState(connection);
        }
    }

    private void assertForwardState(Connection connection) throws Exception {
        assertEquals(1, countRows(connection, "select count(*) from liquibase_011_legacy_church_name_index"));
        assertEquals(1, countRows(connection, "select count(*) from databasechangelog "
                + "where id = '011-reconcile-legacy-global-church-name-unique-h2'"));
        assertEquals(1, countRows(connection, "select count(*) from databasechangelog "
                + "where id = '012-use-soft-delete-aware-assignment-uniqueness-v2-h2'"));

        execute(connection, "insert into churches(id, name, parent_scope_id, deleted) values (1, 'X', 0, false)");
        execute(connection, "insert into subchurch_admin_assignments"
                + "(id, church_id, assignee_user_id, status, deleted) values (1, 1, 20, 'ACTIVE', true)");
        execute(connection, "insert into subchurch_admin_assignments"
                + "(id, church_id, assignee_user_id, status, deleted) values (2, 1, 20, 'ACTIVE', false)");
        assertThrows(SQLException.class, () -> execute(connection,
                "insert into subchurch_admin_assignments"
                        + "(id, church_id, assignee_user_id, status, deleted) values (3, 1, 20, 'ACTIVE', false)"));
        assertEquals(1, countRows(connection, "select count(*) from liquibase_011_legacy_church_name_index "
                + "where index_name = 'LEGACY_CHURCH_NAME_UNIQUE'"));

        execute(connection, "delete from subchurch_admin_assignments");
        execute(connection, "delete from churches");
    }

    private void assertLegacyState(Connection connection) throws Exception {
        assertFalse(tableExists(connection, "liquibase_011_legacy_church_name_index"));
        assertEquals(0, countRows(connection, "select count(*) from databasechangelog "
                + "where id = '011-reconcile-legacy-global-church-name-unique-h2'"));
        assertEquals(0, countRows(connection, "select count(*) from databasechangelog "
                + "where id = '012-use-soft-delete-aware-assignment-uniqueness-v2-h2'"));

        execute(connection, "insert into churches(id, name, parent_scope_id, deleted) values (1, 'X', 0, false)");
        assertThrows(SQLException.class, () -> execute(connection,
                "insert into churches(id, name, parent_scope_id, deleted) values (2, 'X', 0, false)"));

        execute(connection, "insert into subchurch_admin_assignments"
                + "(id, church_id, assignee_user_id, status, deleted) values (1, 1, 20, 'ACTIVE', true)");
        assertThrows(SQLException.class, () -> execute(connection,
                "insert into subchurch_admin_assignments"
                        + "(id, church_id, assignee_user_id, status, deleted) values (2, 1, 20, 'ACTIVE', false)"));

        execute(connection, "delete from subchurch_admin_assignments");
        execute(connection, "delete from churches");
    }

    private void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private int countRows(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            assertTrue(result.next());
            return result.getInt(1);
        }
    }

    private boolean tableExists(Connection connection, String table) throws SQLException {
        try (ResultSet result = connection.getMetaData().getTables(null, "PUBLIC", table.toUpperCase(), new String[]{"TABLE"})) {
            return result.next();
        }
    }
}
