package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * T046 (US5): ledger append-only protection per FR-020.
 *
 * <p>Covers spec.md FR-020 (the audit ledger accepts appends only; modification
 * and deletion are denied) and data-model.md section 8 (never update or
 * delete). One seeded {@code member_audit_events} row receives a direct
 * UPDATE and a direct DELETE via plain {@code JdbcTemplate} so no service
 * layer can mask the denial. Each attempt must fail with the exact denial
 * token, history must stay intact, and a fresh append must still succeed.
 *
 * <p>The deny triggers are MySQL-only {@code SIGNAL} DDL (022): H2 accepts
 * no SQL-body triggers, and a MySQL account without trigger privileges
 * cannot install them. The UPDATE/DELETE tests therefore gate on trigger
 * presence via {@code assumeTrue}: they prove the guard where it exists
 * and skip cleanly where it cannot. A missing guard is never asserted as
 * a pass (fail-open forbidden).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t046"
})
@Import(TestCacheConfig.class)
class VerificationLedgerImmutabilityIT {

    private static final long CHURCH_ID = 1L;
    private static final long SUBJECT_MEMBER_ID = 1002L;

    private static final String DENY_UPDATE_TOKEN = "VERIFICATION_LEDGER_DENY_UPDATE";
    private static final String DENY_DELETE_TOKEN = "VERIFICATION_LEDGER_DENY_DELETE";

    private static final String DENY_UPDATE_TRIGGER =
            "trg_member_audit_events_deny_update";
    private static final String DENY_DELETE_TRIGGER =
            "trg_member_audit_events_deny_delete";

    private static final String SEED_OUTCOME = "SUCCESS";
    private static final String SEED_EVENT_TYPE = "STATUS_CHANGE";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired JdbcTemplate jdbcTemplate;

    private String seedIdempotencyKey;
    private long seedRowId;

    @BeforeEach
    void seedLedgerRow() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
        // The seed cleanup DELETE is itself denied once the 022 guards are
        // installed, so it may only run where the guard is absent. Where the
        // guard is present, assertions below stay relative to the pre-test
        // count, so leftover rows from earlier methods cannot break them.
        if (!ledgerDenyGuardsPresent()) {
            jdbcTemplate.update("DELETE FROM member_audit_events WHERE subject_member_id = ?",
                    SUBJECT_MEMBER_ID);
        }
        seedIdempotencyKey = "t046-seed-" + UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO member_audit_events (event_type, actor_id,"
                + " subject_member_id, church_id, prior_status, new_status, outcome,"
                + " reason_text, idempotency_key, event_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                SEED_EVENT_TYPE, 900L, SUBJECT_MEMBER_ID, CHURCH_ID,
                "pending_verification", "verified", SEED_OUTCOME,
                "T046 seed approval note", seedIdempotencyKey, LocalDateTime.now());
        seedRowId = jdbcTemplate.queryForObject("SELECT id FROM member_audit_events"
                + " WHERE subject_member_id = ? AND idempotency_key = ?",
                Long.class, SUBJECT_MEMBER_ID, seedIdempotencyKey);
    }

    @Test
    void updateAttemptFailsWithExactDenialAndHistoryIntact() {
        assumeTrue(ledgerDenyGuardsPresent(),
                "022 ledger deny triggers absent (H2 or MySQL without trigger"
                        + " privilege): guard cannot be proven here, skipping");
        Map<String, Object> before = readSeedRow();
        long countBefore = countForSubject();

        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE member_audit_events"
                + " SET outcome = 'DENIED', reason_text = 'tampered'"
                + " WHERE id = ?", seedRowId))
                .as("ledger UPDATE must fail with exact denial %s", DENY_UPDATE_TOKEN)
                .hasMessageContaining(DENY_UPDATE_TOKEN);

        assertThat(readSeedRow())
                .as("failed UPDATE must leave ledger history intact")
                .isEqualTo(before);
        assertThat(countForSubject())
                .as("failed UPDATE must not add or remove ledger rows")
                .isEqualTo(countBefore);
    }

    @Test
    void deleteAttemptFailsWithExactDenialAndHistoryIntact() {
        assumeTrue(ledgerDenyGuardsPresent(),
                "022 ledger deny triggers absent (H2 or MySQL without trigger"
                        + " privilege): guard cannot be proven here, skipping");
        Map<String, Object> before = readSeedRow();
        long countBefore = countForSubject();

        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM member_audit_events WHERE id = ?", seedRowId))
                .as("ledger DELETE must fail with exact denial %s", DENY_DELETE_TOKEN)
                .hasMessageContaining(DENY_DELETE_TOKEN);

        assertThat(readSeedRow())
                .as("failed DELETE must leave ledger history intact")
                .isEqualTo(before);
        assertThat(countForSubject())
                .as("failed DELETE must not remove ledger rows")
                .isEqualTo(countBefore);
    }

    @Test
    void appendRemainsAcceptedWhileMutationsStayBlocked() {
        long countBefore = countForSubject();
        String appendKey = "t046-append-" + UUID.randomUUID();
        int inserted = jdbcTemplate.update("INSERT INTO member_audit_events (event_type,"
                + " actor_id, subject_member_id, church_id, prior_status, new_status,"
                + " outcome, reason_text, idempotency_key, event_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                SEED_EVENT_TYPE, 900L, SUBJECT_MEMBER_ID, CHURCH_ID,
                "pending_verification", "verified", SEED_OUTCOME,
                "T046 follow-up append", appendKey, LocalDateTime.now());

        assertThat(inserted)
                .as("ledger must still accept appends while UPDATE/DELETE stay blocked")
                .isEqualTo(1);
        assertThat(countForSubject())
                .as("accepted append must grow history by exactly one row")
                .isEqualTo(countBefore + 1);

        // Cleanup is itself a DELETE, denied once the 022 guards are
        // installed; only remove the append row where the guard is absent.
        if (!ledgerDenyGuardsPresent()) {
            jdbcTemplate.update("DELETE FROM member_audit_events WHERE idempotency_key = ?",
                    appendKey);
        }
    }

    private Map<String, Object> readSeedRow() {
        return jdbcTemplate.queryForMap("SELECT event_type, actor_id, subject_member_id,"
                + " church_id, prior_status, new_status, outcome, reason_text,"
                + " idempotency_key FROM member_audit_events WHERE id = ?", seedRowId);
    }

    private Long countForSubject() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM member_audit_events"
                + " WHERE subject_member_id = ?", Long.class, SUBJECT_MEMBER_ID);
    }

    /**
     * True only when both 022 deny triggers are installed on
     * {@code member_audit_events}. The check is written against the portable
     * {@code information_schema.triggers} columns (no MySQL-only
     * {@code DATABASE()} predicate) so it runs on H2 too, where it returns
     * false; any query failure (unknown view, restricted privileges) also
     * means "guard not proven" and returns false. Callers must
     * {@code assumeTrue} on this, never assert a pass from false.
     */
    private boolean ledgerDenyGuardsPresent() {
        try {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.triggers"
                            + " WHERE event_object_table = 'member_audit_events'"
                            + " AND trigger_name IN (?, ?)",
                    Integer.class, DENY_UPDATE_TRIGGER, DENY_DELETE_TRIGGER);
            return count != null && count == 2;
        } catch (DataAccessException ex) {
            return false;
        }
    }
}
