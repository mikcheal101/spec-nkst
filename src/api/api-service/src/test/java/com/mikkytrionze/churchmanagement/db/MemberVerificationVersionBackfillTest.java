package com.mikkytrionze.churchmanagement.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationAuditStore;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationBadRequestException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationReviewGuards;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

/**
 * ASD-STE100 C3: 021 backfilled {@code version = 0} on pre-existing
 * {@code member_verification_status} rows while the entity contract starts at
 * 1 and the guards reject anything below 1 (400) and the decision service
 * requires stored == expected (409). Migrated rows were permanently wedged.
 * 025 remaps 0 to 1. Runs on H2 (no Testcontainers): 025 is engine-neutral,
 * unlike the MySQL-only 021 unique/index guards documented in its header.
 */
class MemberVerificationVersionBackfillTest {

    private static final String CHANGELOG =
            "db/changelog/v2/025-member-verification-version-backfill.xml";

    private JdbcTemplate jdbc;
    private String dbUrl;

    @BeforeEach
    void fixturePost021DatabaseWithZeroBackfilledRows() throws Exception {
        // Isolated in-memory DB per test: Liquibase records 025-01 as
        // EXECUTED in DATABASECHANGELOG, so sharing one DB across tests
        // would MARK_RAN-skip the rerun path this suite must exercise.
        dbUrl = "jdbc:h2:mem:ver025_"
                + java.util.UUID.randomUUID().toString().replace("-", "")
                + ";DB_CLOSE_DELAY=-1";
        SimpleDriverDataSource dataSource =
                new SimpleDriverDataSource(new org.h2.Driver(), dbUrl, "sa", "");
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("DROP TABLE IF EXISTS member_audit_events");
        jdbc.execute("DROP TABLE IF EXISTS member_verification_status");
        jdbc.execute("CREATE TABLE member_verification_status ("
                + "member_id BIGINT PRIMARY KEY, status VARCHAR(32) NOT NULL, "
                + "effective_at TIMESTAMP NOT NULL, version BIGINT NOT NULL)");
        jdbc.execute("CREATE TABLE member_audit_events ("
                + "id BIGINT AUTO_INCREMENT PRIMARY KEY, event_type VARCHAR(64), "
                + "actor_id BIGINT, subject_member_id BIGINT NOT NULL, church_id BIGINT, "
                + "prior_status VARCHAR(32), new_status VARCHAR(32), outcome VARCHAR(16), "
                + "reason_text CLOB, idempotency_key VARCHAR(128), "
                + "event_at TIMESTAMP NOT NULL)");
        // Two rows in the 021 backfill state (version 0) plus one healthy
        // control row that 025 must leave untouched.
        jdbc.update("INSERT INTO member_verification_status "
                + "(member_id, status, effective_at, version) VALUES (7, 'pending_verification',"
                + " CURRENT_TIMESTAMP, 0), (8, 'pending_verification', CURRENT_TIMESTAMP, 0),"
                + " (9, 'pending_verification', CURRENT_TIMESTAMP, 2)");
    }

    @Test
    void zeroBackfilledRowsBecomeApprovableAtVersionOne() throws Exception {
        // RED: the C3 wedge on the pre-fix rows. A client cannot send 0
        // (400: version must be at least 1) and sending 1 mismatches
        // storage (409: stored 0 != expected 1), using the real guard.
        MemberVerificationReviewGuards guards =
                new MemberVerificationReviewGuards(null, null, null);
        assertThrows(VerificationBadRequestException.class,
                () -> guards.requireReviewVersion(0));
        assertTrue(storedVersion(7) != 1,
                "Pre-fix row must still show the wedged version 0");

        apply025();

        // GREEN: queue advertises 1 (controller maps null to 1, DB now
        // holds 1) and the approve gate accepts version 1.
        assertEquals(1, storedVersion(7));
        assertEquals(1, storedVersion(8));
        assertEquals(2, storedVersion(9), "Healthy rows must be untouched");
        Integer queueVersion = storedVersion(7);
        int advertised = queueVersion == null ? 1 : queueVersion;
        assertEquals(1, advertised);
        assertEquals(1, guards.requireReviewVersion(advertised));
        assertEquals(storedVersion(7), (Integer) advertised);

        // Approve writes exactly one SUCCESS audit row (mirrors
        // MemberVerificationDecisionService.approve success path).
        MemberVerificationAuditStore audits =
                new MemberVerificationAuditStore(jdbc, null, null);
        audits.insertAuditGuarded(3L, 7L, 1L, "pending_verification", "verified",
                "{\"note\":\"ok\"}", "key-025-approve-7", LocalDateTime.now());
        assertEquals(1, successAuditRows(7L));
    }

    @Test
    void backfillRerunIsANoOpAndDocumentsTheH2Gap() throws Exception {
        apply025();
        apply025();
        assertEquals(1, storedVersion(7));
        assertEquals(1, storedVersion(8));
        assertEquals(2, storedVersion(9));

        String xml;
        try (var stream = getClass().getResourceAsStream("/" + CHANGELOG)) {
            assertTrue(stream != null, "Missing changelog resource: " + CHANGELOG);
            xml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertTrue(xml.contains("H2"),
                "025 header must carry the M4 H2-gap note (021 stays untouched)");
        assertTrue(xml.contains("One-way data fix"),
                "025 rollback must document why it is a no-op");
    }

    private void apply025() throws Exception {
        try (Connection connection = DriverManager.getConnection(dbUrl, "sa", "")) {
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            Liquibase liquibase = new Liquibase(
                    CHANGELOG, new ClassLoaderResourceAccessor(), database);
            liquibase.update(new Contexts(), new LabelExpression());
            liquibase.close();
        }
    }

    private Integer storedVersion(long memberId) {
        return jdbc.queryForObject(
                "SELECT version FROM member_verification_status WHERE member_id = ?",
                Integer.class, memberId);
    }

    private Integer successAuditRows(long memberId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM member_audit_events"
                + " WHERE subject_member_id = ? AND new_status = 'verified'"
                + " AND outcome = 'SUCCESS'", Integer.class, memberId);
    }
}
