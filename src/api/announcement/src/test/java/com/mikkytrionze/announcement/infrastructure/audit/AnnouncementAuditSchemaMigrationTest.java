package com.mikkytrionze.announcement.infrastructure.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Proves the master changelog creates the announcement_audit table that
 * {@link AnnouncementAuditWriter.AuditRecord} writes to. H2 runs in MySQL mode so
 * every changeset executes against the same dialect family as the deployed schema.
 */
class AnnouncementAuditSchemaMigrationTest {

    private static final String MASTER_CHANGELOG = "db/changelog/db.changelog-master.xml";

    private static final String JDBC_URL =
            "jdbc:h2:mem:announcement-audit-schema;MODE=MySQL;DB_CLOSE_DELAY=-1";

    private static final String TABLE = "ANNOUNCEMENT_AUDIT";

    private static final Map<String, Integer> EXPECTED_TYPES = Map.ofEntries(
            Map.entry("ID", Types.BIGINT),
            Map.entry("ANNOUNCEMENT_ID", Types.BIGINT),
            Map.entry("CHURCH_ID", Types.BIGINT),
            Map.entry("ACTOR_ID", Types.VARCHAR),
            Map.entry("ACTOR_ROLES", Types.CLOB),
            Map.entry("ACTION", Types.VARCHAR),
            Map.entry("OUTCOME", Types.VARCHAR),
            Map.entry("REASON_CODE", Types.VARCHAR),
            Map.entry("CORRELATION_ID", Types.VARCHAR),
            Map.entry("OCCURRED_AT", Types.TIMESTAMP));

    private static final Set<String> NULLABLE_COLUMNS =
            Set.of("ANNOUNCEMENT_ID", "ACTOR_ROLES", "REASON_CODE", "CORRELATION_ID");

    private static Connection connection;

    private static Liquibase liquibase;

    @BeforeAll
    static void migrateMasterChangelog() throws Exception {
        connection = DriverManager.getConnection(JDBC_URL, "sa", "");
        Database database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(new JdbcConnection(connection));
        liquibase = new Liquibase(MASTER_CHANGELOG, new ClassLoaderResourceAccessor(), database);
        liquibase.update();
    }

    @AfterAll
    static void closeResources() throws Exception {
        if (liquibase != null) {
            liquibase.close();
        }
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    void masterChangelogCreatesEveryEntityColumnWithMatchingTypeAndNullability() throws SQLException {
        Map<String, Integer> types = new TreeMap<>();
        Map<String, Boolean> nullable = new TreeMap<>();
        try (ResultSet rows = connection.getMetaData().getColumns(null, null, TABLE, null)) {
            while (rows.next()) {
                String column = upper(rows.getString("COLUMN_NAME"));
                types.put(column, rows.getInt("DATA_TYPE"));
                nullable.put(column, rows.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls);
            }
        }

        assertEquals(EXPECTED_TYPES.keySet(), types.keySet(), "announcement_audit columns");
        assertEquals(EXPECTED_TYPES, types, "announcement_audit column types");
        EXPECTED_TYPES.keySet().forEach(column -> assertEquals(
                NULLABLE_COLUMNS.contains(column), nullable.get(column), column + " nullability"));
    }

    @Test
    void masterChangelogCreatesTheEntityDeclaredIndexes() throws SQLException {
        Map<String, String> indexedColumns = new LinkedHashMap<>();
        try (ResultSet rows = connection.getMetaData().getIndexInfo(null, null, TABLE, false, false)) {
            while (rows.next()) {
                String index = upper(rows.getString("INDEX_NAME"));
                String column = upper(rows.getString("COLUMN_NAME"));
                if (index != null && column != null) {
                    indexedColumns.putIfAbsent(index, column);
                }
            }
        }

        assertEquals("CHURCH_ID", indexedColumns.get("IDX_ANN_AUDIT_CHURCH"));
        assertEquals("OUTCOME", indexedColumns.get("IDX_ANN_AUDIT_OUTCOME"));
    }

    @Test
    void auditIdIsAnAutoIncrementPrimaryKey() throws SQLException {
        boolean primaryKey = false;
        String autoIncrement = null;
        try (ResultSet rows = connection.getMetaData().getColumns(null, null, TABLE, "ID")) {
            while (rows.next()) {
                autoIncrement = rows.getString("IS_AUTOINCREMENT");
            }
        }
        try (ResultSet keys = connection.getMetaData().getPrimaryKeys(null, null, TABLE)) {
            while (keys.next()) {
                primaryKey = primaryKey || "ID".equals(upper(keys.getString("COLUMN_NAME")));
            }
        }

        assertTrue(primaryKey, "announcement_audit.id must be the primary key");
        assertEquals("YES", autoIncrement, "announcement_audit.id must auto increment");
    }

    private static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }
}
