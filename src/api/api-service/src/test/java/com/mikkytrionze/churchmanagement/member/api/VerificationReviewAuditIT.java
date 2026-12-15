package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.List;
import java.util.Map;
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
import org.springframework.test.web.servlet.MvcResult;

/**
 * T043 (US5): audit ledger holds exact event counts and reason codes.
 *
 * <p>Covers spec.md FR-018 (one secret-free event per queue view,
 * approval, rejection, conflict, and gating change), FR-019 (actor,
 * role and scope, church, member, submission, before-state,
 * after-state, and correlation identifier on every event), and SC-007
 * (every view and decision yields a complete event). One queue view,
 * one approval, one rejection, and one approve-reject conflict run in
 * order. The ledger must grow by exactly five rows: one queue view,
 * one approval, one rejection carrying the rejection reason code, one
 * winning decision, and one conflict. No row may hold secrets.
 *
 * <p>Expected state: this test FAILS until T047 writes a ledger event
 * for the queue view and T048 writes decision, conflict, and gating
 * events with the full FR-019 field set.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t043"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewAuditIT {

    private static final long CHURCH_ID = 1L;
    private static final long APPROVE_TARGET = 1001L;
    private static final long REJECT_TARGET = 1002L;
    private static final long CONFLICT_TARGET = 1003L;
    private static final String REJECT_REASON =
            "Baptism date is missing from the record.";
    private static final String STATE_PENDING = "pending_verification";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
        seedPending(APPROVE_TARGET);
        seedPending(REJECT_TARGET);
        seedPending(CONFLICT_TARGET);
    }

    @Test
    void queueViewApprovalRejectionConflictEmitExactLedgerEvents() throws Exception {
        long base = auditMaxId();
        String clerk = bearer("clerk-a");
        String reviewerTwo = bearer("clerk-self");
        String viewCorrelation = UUID.randomUUID().toString();

        MvcResult queue = mockMvc.perform(get(queueUrl())
                        .param("state", STATE_PENDING)
                        .param("size", "50")
                        .header("Authorization", clerk)
                        .header("X-Correlation-ID", viewCorrelation)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.total").isNumber())
                .andReturn();
        assertThat(auditMaxId())
                .as("one queue view must append exactly one ledger event")
                .isEqualTo(base + 1);
        Map<String, Object> viewRow = auditRow(base + 1);
        assertViewRow(viewRow, viewCorrelation);
        assertNoSecrets("queue view response", queue.getResponse().getContentAsString());
        assertNoSecrets("queue view ledger row", rowString(viewRow));

        String approveKey = MemberTierFixtures.correlationId();
        mockMvc.perform(post(actionUrl(APPROVE_TARGET, "approve"))
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", approveKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("verified"));
        assertThat(auditMaxId())
                .as("one approval must append exactly one ledger event")
                .isEqualTo(base + 2);
        Map<String, Object> approvalRow = auditRow(base + 2);
        assertDecisionRow(approvalRow, APPROVE_TARGET, "verified", approveKey);
        assertThat(reasonOf(base + 2))
                .as("approval event must not carry the rejection reason code")
                .doesNotContain(REJECT_REASON);
        assertNoSecrets("approval ledger row", rowString(approvalRow));

        String rejectKey = MemberTierFixtures.correlationId();
        mockMvc.perform(post(actionUrl(REJECT_TARGET, "reject"))
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", rejectKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("rejected"))
                .andExpect(jsonPath("$.reasons[0]").value(REJECT_REASON));
        assertThat(auditMaxId())
                .as("one rejection must append exactly one ledger event")
                .isEqualTo(base + 3);
        Map<String, Object> rejectionRow = auditRow(base + 3);
        assertDecisionRow(rejectionRow, REJECT_TARGET, "rejected", rejectKey);
        assertThat(reasonOf(base + 3))
                .as("rejection event must carry the exact rejection reason code")
                .contains(REJECT_REASON);
        assertNoSecrets("rejection ledger row", rowString(rejectionRow));

        String winKey = MemberTierFixtures.correlationId();
        mockMvc.perform(post(actionUrl(CONFLICT_TARGET, "approve"))
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", winKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("verified"));
        long preConflict = auditMaxId();
        String loseKey = MemberTierFixtures.correlationId();
        String loserBody = mockMvc.perform(post(actionUrl(CONFLICT_TARGET, "reject"))
                        .header("Authorization", reviewerTwo)
                        .header("Idempotency-Key", loseKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody(1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").exists())
                .andExpect(jsonPath("$.message").exists())
                .andReturn().getResponse().getContentAsString();
        assertThat(loserBody).doesNotContain("\"outcome\"");
        assertThat(auditMaxId())
                .as("one conflict must append exactly one conflict ledger event")
                .isEqualTo(preConflict + 1);
        Map<String, Object> conflictRow = auditRow(preConflict + 1);
        assertThat(rowString(conflictRow).toLowerCase())
                .as("conflict event must name the conflict outcome")
                .contains("conflict");
        assertThat(statusOf(CONFLICT_TARGET)).isEqualTo("verified");
        assertNoSecrets("losing conflict response", loserBody);
        assertNoSecrets("conflict ledger row", rowString(conflictRow));

        assertThat(auditMaxId() - base)
                .as("one view plus one approval plus one rejection plus one"
                        + " conflict pair must hold exactly five ledger events")
                .isEqualTo(5);
        List<Map<String, Object>> fresh = auditRowsSince(base);
        assertThat(fresh).hasSize(5);
        for (Map<String, Object> row : fresh) {
            assertNoSecrets("ledger row id=" + field(row, "id"), rowString(row));
        }
    }

    private void assertViewRow(Map<String, Object> row, String correlation) {
        assertThat(field(row, "actor_id").toString())
                .as("queue view event must hold the viewing actor")
                .isEqualTo(String.valueOf(MemberTierFixtures.uidFor("clerk-a")));
        assertThat(field(row, "church_id").toString())
                .as("queue view event must hold the scoped church")
                .isEqualTo(String.valueOf(CHURCH_ID));
        assertThat(rowString(row))
                .as("queue view event must hold the request correlation identifier")
                .contains(correlation);
    }

    private void assertDecisionRow(Map<String, Object> row, long memberId,
            String after, String idempotencyKey) {
        assertThat(field(row, "actor_id").toString())
                .as("decision event must hold the reviewer actor")
                .isEqualTo(String.valueOf(MemberTierFixtures.uidFor("clerk-a")));
        assertThat(rowString(row).toLowerCase())
                .as("decision event must hold the reviewer role and scope")
                .contains("clerk");
        assertThat(field(row, "church_id").toString())
                .as("decision event must hold the scoped church")
                .isEqualTo(String.valueOf(CHURCH_ID));
        assertThat(field(row, "subject_member_id").toString())
                .as("decision event must hold the member and submission")
                .isEqualTo(String.valueOf(memberId));
        assertThat(field(row, "prior_status"))
                .as("decision event must hold the before-state")
                .isEqualTo(STATE_PENDING);
        assertThat(field(row, "new_status"))
                .as("decision event must hold the after-state")
                .isEqualTo(after);
        assertThat(field(row, "idempotency_key"))
                .as("decision event must hold the correlation identifier")
                .isEqualTo(idempotencyKey);
        assertThat(field(row, "event_at")).isNotNull();
    }

    private void assertNoSecrets(String where, String value) {
        assertThat(value == null ? "" : value.toLowerCase())
                .as("no secret may leak into %s", where)
                .doesNotContain("password")
                .doesNotContain("passwd")
                .doesNotContain("bearer")
                .doesNotContain("authorization");
    }

    private String queueUrl() {
        return "/api/v1/churches/" + CHURCH_ID + "/verifications";
    }

    private String actionUrl(long memberId, String action) {
        return "/api/v1/churches/" + CHURCH_ID + "/verifications/"
                + memberId + "/" + action;
    }

    private String rejectBody(int version) {
        return "{\"version\":" + version + ",\"reasons\":[\"" + REJECT_REASON + "\"]}";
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

    private String statusOf(long memberId) {
        return jdbcTemplate.queryForObject("SELECT status"
                + " FROM member_verification_status WHERE member_id = ?",
                String.class, memberId);
    }

    private long auditMaxId() {
        Long max = jdbcTemplate.queryForObject(
                "SELECT COALESCE(MAX(id), 0) FROM member_audit_events", Long.class);
        return max == null ? 0 : max;
    }

    private Map<String, Object> auditRow(long id) {
        return jdbcTemplate.queryForMap(
                "SELECT * FROM member_audit_events WHERE id = ?", id);
    }

    private List<Map<String, Object>> auditRowsSince(long beforeMaxId) {
        return jdbcTemplate.queryForList("SELECT * FROM member_audit_events"
                + " WHERE id > ? ORDER BY id", beforeMaxId);
    }

    private String reasonOf(long id) {
        String reason = jdbcTemplate.queryForObject("SELECT reason_text"
                + " FROM member_audit_events WHERE id = ?", String.class, id);
        return reason == null ? "" : reason;
    }

    private Object field(Map<String, Object> row, String name) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return String.valueOf(entry.getValue());
            }
        }
        return null;
    }

    private String rowString(Map<String, Object> row) {
        StringBuilder flat = new StringBuilder();
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            flat.append(entry.getKey()).append('=')
                    .append(String.valueOf(entry.getValue())).append(';');
        }
        return flat.toString();
    }
}
