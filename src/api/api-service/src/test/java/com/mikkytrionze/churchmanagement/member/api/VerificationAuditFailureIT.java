package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T045 (US5): decision rollback with no partial state when the audit write fails.
 *
 * <p>Covers the spec.md edge case ("Audit write fails during a decision. The
 * decision fails cleanly. No partial state remains.") and data-model.md
 * section 8 ("Fail the decision if the audit write fails. Leave no partial
 * state."). Each test first proves the decision path exists with an intact
 * ledger (200 with the committed outcome), then makes the audit ledger
 * unavailable so the decision audit write fails. The failed decision must
 * answer {@code 500} with the exact dedicated {@code AUDIT_WRITE_FAILED}
 * vocabulary (never the generic {@code INTERNAL_ERROR} that unmapped paths
 * produce), carry no decision payload, leak no idempotency key, keep the
 * verification status and version pending, keep the member tier (gating
 * state) unchanged, and append no audit row.
 *
 * <p>Expected state: this test FAILS until T021 wires the church-scoped
 * decision endpoints and T048 maps an audit failure to the exact
 * {@code AUDIT_WRITE_FAILED} failure with full rollback.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t045"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationAuditFailureIT {

    private static final long CHURCH_ID = 1L;
    private static final long APPROVE_TARGET = 1002L;
    private static final long REJECT_TARGET = 1003L;

    private static final String STATE_PENDING = "pending_verification";

    private static final String ERROR_CODE = "AUDIT_WRITE_FAILED";
    private static final String ERROR_MESSAGE =
            "Verification decision could not be recorded. Please try again later.";

    private static final String REJECT_REASON =
            "Baptism date is missing from the record.";

    private static final String AUDIT_TABLE = "member_audit_events";
    private static final String AUDIT_TABLE_DOWN = "member_audit_events_down";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void approveRollsBackWithNoPartialStateWhenAuditWriteFails() throws Exception {
        seedPending(APPROVE_TARGET);
        proveDecisionPathExists(APPROVE_TARGET, "approve",
                "{\"version\":" + currentVersion(APPROVE_TARGET) + "}", "verified");

        seedPending(APPROVE_TARGET);
        int version = currentVersion(APPROVE_TARGET);
        String tierBefore = tierOf(APPROVE_TARGET);
        long auditBefore = auditCount();
        String key = UUID.randomUUID().toString();

        breakAuditLedger();
        try {
            String body = mockMvc.perform(post(actionUrl(APPROVE_TARGET, "approve"))
                            .header("Authorization", bearer("clerk-a"))
                            .header("Idempotency-Key", key)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"version\":" + version + "}"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value(ERROR_CODE))
                    .andExpect(jsonPath("$.message").value(ERROR_MESSAGE))
                    .andReturn().getResponse().getContentAsString();

            assertThat(body)
                    .as("failed decision must carry no decision payload")
                    .doesNotContain("\"outcome\"")
                    .doesNotContain("\"reviewerId\"")
                    .doesNotContain("\"verified\"");
            assertThat(body)
                    .as("failed decision must not echo the idempotency key")
                    .doesNotContain(key);
            assertThat(statusOf(APPROVE_TARGET))
                    .as("rolled-back approve must keep the pending status")
                    .isEqualTo(STATE_PENDING);
            assertThat(currentVersion(APPROVE_TARGET))
                    .as("rolled-back approve must not advance the version")
                    .isEqualTo(version);
            assertThat(tierOf(APPROVE_TARGET))
                    .as("rolled-back approve must leave the gating tier unchanged")
                    .isEqualTo(tierBefore);
        } finally {
            restoreAuditLedger();
        }

        assertThat(auditCount())
                .as("rolled-back approve must append no audit row")
                .isEqualTo(auditBefore);
        assertThat(statusOf(APPROVE_TARGET))
                .as("restored ledger must still show the pending status")
                .isEqualTo(STATE_PENDING);
    }

    @Test
    void rejectRollsBackWithNoPartialStateWhenAuditWriteFails() throws Exception {
        seedPending(REJECT_TARGET);
        proveDecisionPathExists(REJECT_TARGET, "reject",
                "{\"version\":" + currentVersion(REJECT_TARGET)
                        + ",\"reasons\":[\"" + REJECT_REASON + "\"]}", "rejected");

        seedPending(REJECT_TARGET);
        int version = currentVersion(REJECT_TARGET);
        String tierBefore = tierOf(REJECT_TARGET);
        long auditBefore = auditCount();
        String key = UUID.randomUUID().toString();

        breakAuditLedger();
        try {
            String body = mockMvc.perform(post(actionUrl(REJECT_TARGET, "reject"))
                            .header("Authorization", bearer("clerk-a"))
                            .header("Idempotency-Key", key)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"version\":" + version
                                    + ",\"reasons\":[\"" + REJECT_REASON + "\"]}"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value(ERROR_CODE))
                    .andExpect(jsonPath("$.message").value(ERROR_MESSAGE))
                    .andReturn().getResponse().getContentAsString();

            assertThat(body)
                    .as("failed decision must carry no decision payload")
                    .doesNotContain("\"outcome\"")
                    .doesNotContain("\"reviewerId\"")
                    .doesNotContain("\"rejected\"");
            assertThat(body)
                    .as("failed decision must not echo the idempotency key")
                    .doesNotContain(key);
            assertThat(statusOf(REJECT_TARGET))
                    .as("rolled-back reject must keep the pending status")
                    .isEqualTo(STATE_PENDING);
            assertThat(currentVersion(REJECT_TARGET))
                    .as("rolled-back reject must not advance the version")
                    .isEqualTo(version);
            assertThat(tierOf(REJECT_TARGET))
                    .as("rolled-back reject must leave the gating tier unchanged")
                    .isEqualTo(tierBefore);
        } finally {
            restoreAuditLedger();
        }

        assertThat(auditCount())
                .as("rolled-back reject must append no audit row")
                .isEqualTo(auditBefore);
        assertThat(statusOf(REJECT_TARGET))
                .as("restored ledger must still show the pending status")
                .isEqualTo(STATE_PENDING);
    }

    /**
     * Proves the church-scoped decision endpoint exists by committing one
     * decision with an intact ledger. Without this leg the rollback asserts
     * below would pass trivially against a missing endpoint.
     */
    private void proveDecisionPathExists(long memberId, String action,
            String body, String outcome) throws Exception {
        mockMvc.perform(post(actionUrl(memberId, action))
                        .header("Authorization", bearer("clerk-a"))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value(outcome));
    }

    private String actionUrl(long memberId, String action) {
        return "/api/v1/churches/" + CHURCH_ID + "/verifications/"
                + memberId + "/" + action;
    }

    private String bearer(String subject) {
        return MemberTierFixtures.bearer(
                jwtUtil, subject, MemberTierFixtures.clerkClaims(CHURCH_ID));
    }

    private void seedPending(long memberId) {
        jdbcTemplate.update(
                "DELETE FROM member_verification_status WHERE member_id = ?", memberId);
        jdbcTemplate.update("INSERT INTO member_verification_status"
                + " (member_id, status, effective_at, version)"
                + " VALUES (?, '" + STATE_PENDING + "', CURRENT_TIMESTAMP, 1)",
                memberId);
    }

    private void breakAuditLedger() {
        jdbcTemplate.execute(
                "ALTER TABLE " + AUDIT_TABLE + " RENAME TO " + AUDIT_TABLE_DOWN);
    }

    private void restoreAuditLedger() {
        jdbcTemplate.execute(
                "ALTER TABLE " + AUDIT_TABLE_DOWN + " RENAME TO " + AUDIT_TABLE);
    }

    private String statusOf(long memberId) {
        return jdbcTemplate.queryForObject("SELECT status"
                + " FROM member_verification_status WHERE member_id = ?",
                String.class, memberId);
    }

    private int currentVersion(long memberId) {
        Integer version = jdbcTemplate.queryForObject("SELECT version"
                + " FROM member_verification_status WHERE member_id = ?",
                Integer.class, memberId);
        return version == null ? 0 : version;
    }

    private String tierOf(long memberId) {
        return jdbcTemplate.queryForObject("SELECT tier FROM members WHERE id = ?",
                String.class, memberId);
    }

    private long auditCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + AUDIT_TABLE, Long.class);
        return count == null ? 0 : count;
    }
}
