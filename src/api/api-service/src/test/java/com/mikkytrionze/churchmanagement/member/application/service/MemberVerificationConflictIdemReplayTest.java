package com.mikkytrionze.churchmanagement.member.application.service;

import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.PENDING_VERIFICATION;
import static com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus.VERIFIED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationAuditWriteFailedException;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationExceptions.VerificationConflictException;
import java.time.LocalDateTime;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Odin C2 (ASD-STE100): a stale-version attempt writes one FAILED conflict row
 * keyed by the client key and throws 409; a retry with the same key must not
 * insert a second row.
 *
 * <p>Without the fix the retry collides with
 * {@code uq_member_audit_idem_replay} and the store wraps it as
 * {@code VerificationAuditWriteFailedException} (500). The contract pins:
 * exactly one FAILED row per (key, version), and every retry rethrows the
 * original {@code VerificationConflictException} (409) with identical
 * current/requested/version args — zero 500s.
 */
class MemberVerificationConflictIdemReplayTest {

    private JdbcTemplate real;
    private MemberVerificationAuditStore audits;

    @BeforeEach
    void setUp() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:verify_conflict_idem_"
                + UUID.randomUUID().toString().replace("-", "") + ";DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        real = new JdbcTemplate(dataSource);
        real.execute("CREATE TABLE member_audit_events (id BIGINT AUTO_INCREMENT PRIMARY KEY,"
                + " event_type VARCHAR(32) NOT NULL, actor_id BIGINT,"
                + " subject_member_id BIGINT NOT NULL, church_id BIGINT,"
                + " prior_status VARCHAR(32), new_status VARCHAR(32),"
                + " outcome VARCHAR(16) NOT NULL, reason_text TEXT,"
                + " idempotency_key VARCHAR(128), event_at TIMESTAMP NOT NULL)");
        real.execute("CREATE UNIQUE INDEX uq_member_audit_idem_replay ON member_audit_events"
                + " (subject_member_id, event_type, outcome, new_status, idempotency_key)");
        audits = new MemberVerificationAuditStore(real, null, null);
    }

    @AfterEach
    void tearDown() {
        real.execute("DROP ALL OBJECTS");
    }

    @Test
    void staleRetryWithSameKey_stays409WithSingleFailedRow() {
        String key = "conflict-key-" + UUID.randomUUID();
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);

        audits.insertConflictAudit(901L, 301L, 1L, PENDING_VERIFICATION, VERIFIED,
                2, 1, key, at);

        VerificationConflictException retry = null;
        try {
            audits.insertConflictAudit(901L, 301L, 1L, PENDING_VERIFICATION, VERIFIED,
                    2, 1, key, at.plusSeconds(1));
            fail("retry with the same key must throw VerificationConflictException (409)");
        } catch (VerificationAuditWriteFailedException auditFailed) {
            fail("retry with the same key must not become 500 AUDIT_WRITE_FAILED", auditFailed);
        } catch (VerificationConflictException conflict) {
            retry = conflict;
        }

        assertTrue(retry != null, "retry must surface the original 409 conflict");
        assertEquals(PENDING_VERIFICATION, retry.getCurrentStatus());
        assertEquals(VERIFIED, retry.getRequestedStatus());
        assertEquals(Integer.valueOf(2), retry.getCurrentVersion());
        assertEquals(1, retry.getRequestedVersion());
        assertTrue(!retry.getMessage().contains(key),
                "409 envelope must not leak the idempotency key");
        assertEquals(Integer.valueOf(1), real.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events WHERE subject_member_id = 301"
                        + " AND outcome = 'FAILED' AND idempotency_key = ?",
                Integer.class, key));
    }

    @Test
    void distinctKeys_writeDistinctConflictRows() {
        LocalDateTime at = LocalDateTime.now().withSecond(0).withNano(0);

        audits.insertConflictAudit(901L, 302L, 1L, PENDING_VERIFICATION, VERIFIED,
                2, 1, "conflict-key-a", at);
        audits.insertConflictAudit(901L, 302L, 1L, PENDING_VERIFICATION, VERIFIED,
                2, 1, "conflict-key-b", at);

        assertEquals(Integer.valueOf(2), real.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events WHERE subject_member_id = 302"
                        + " AND outcome = 'FAILED'",
                Integer.class));
    }
}
