package com.mikkytrionze.announcement.infrastructure.audit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Locale;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Guards the announcements.church_name schema contract: the column is a
 * denormalized display value, so it stays required but not unique, while the
 * composite uniques (church_id+title and church_id+idempotency_key) stay
 * authoritative.
 *
 * <p>The drop of the legacy inline unique is MySQL-scoped: Liquibase requires a
 * constraint name on H2, and H2 generates that name, so the drop cannot be
 * expressed portably in the changelog. H2 proves the NOT NULL and composite
 * uniques here; the MySQL drop is asserted from the changelog and verified on
 * the live MySQL stack.
 */
class AnnouncementsChurchNameUniqueMigrationTest {

    private static final String MASTER_CHANGELOG = "db/changelog/db.changelog-master.xml";

    private static final String DROP_CHANGESET =
            "db/changelog/migrations/026-announcements-church-name-non-unique.xml";

    private static final String JDBC_URL =
            "jdbc:h2:mem:announcement-church-name-schema;MODE=MySQL;DB_CLOSE_DELAY=-1";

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
    static void closeConnection() throws Exception {
        if (liquibase != null) {
            liquibase.close();
        }
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    void churchNameStaysRequired() {
        SQLException error = assertThrows(SQLException.class,
                () -> insertAnnouncement(2L, null, "No church name", "key-3"));

        assertTrue(error.getMessage().toUpperCase(Locale.ROOT).contains("NULL"),
                "church_name must stay NOT NULL: " + error.getMessage());
    }

    @Test
    void compositeChurchTitleUniqueStaysAuthoritative() throws SQLException {
        insertAnnouncement(3L, "Title Church", "Duplicate title", "key-4");

        assertThrows(SQLException.class,
                () -> insertAnnouncement(3L, "Other name", "Duplicate title", "key-5"));
    }

    @Test
    void compositeChurchIdempotencyUniqueStaysAuthoritative() throws SQLException {
        insertAnnouncement(4L, "Idempotent Church", "One", "same-key");

        assertThrows(SQLException.class,
                () -> insertAnnouncement(4L, "Another name", "Two", "same-key"));
    }

    @Test
    void masterChangelogDropsTheLegacyChurchNameUniqueOnMysql() throws Exception {
        String changeset = resource(DROP_CHANGESET);

        assertTrue(resource(MASTER_CHANGELOG).contains(
                        "migrations/026-announcements-church-name-non-unique.xml"),
                "the master changelog must include changeset 026");
        assertTrue(changeset.contains("dbms=\"mysql\""),
                "the drop is MySQL-scoped because H2 cannot name the inline constraint");
        assertTrue(changeset.contains("<dropUniqueConstraint"),
                "the legacy unique must be dropped");
        assertTrue(changeset.contains("constraintName=\"church_name\""),
                "the dropped constraint is the legacy church_name unique");
    }

    private static String resource(String path) throws Exception {
        try (InputStream stream = AnnouncementsChurchNameUniqueMigrationTest.class
                .getClassLoader().getResourceAsStream(path)) {
            assertNotNull(stream, path + " must be on the classpath");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void insertAnnouncement(
            Long churchId, String churchName, String title, String idempotencyKey) throws SQLException {
        String sql = "INSERT INTO announcements (church_id, church_name, title, content, priority,"
                + " roles_allowed, idempotency_key, expires_at)"
                + " VALUES (?, ?, ?, 'content', 'NORMAL', '[]', ?, TIMESTAMP '2030-01-01 00:00:00')";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, churchId);
            statement.setString(2, churchName);
            statement.setString(3, title);
            statement.setString(4, idempotencyKey);
            statement.executeUpdate();
        }
    }
}
