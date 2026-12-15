package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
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

/**
 * T018 (US2): concurrent approve-reject conflict with no silent overwrite.
 *
 * <p>Covers spec.md FR-010 (optimistic concurrency via the version token;
 * stale writes fail with a conflict) and SC-004 (conflicting decisions yield
 * one committed outcome plus one explicit conflict). Two authorized reviewers
 * of Church A race on one pending submission with the same version token:
 * the first decision commits (200) and the second fails with 409, the state
 * row shows exactly one transition, and the audit ledger shows one decision
 * event plus one conflict event.
 *
 * <p>Addressing assumption: {@code submissionId} resolves to the member's
 * current pending version (the status table is keyed by {@code member_id}
 * per data-model.md). If T012 names submission ids differently, update the
 * URL helper only; the one-outcome-plus-one-conflict assertions stand.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t018"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewConflictIT {

    private static final long CHURCH_ID = 1L;
    private static final long APPROVE_TARGET = 1002L;
    private static final long REJECT_TARGET = 1003L;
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
    }

    @Test
    void approveWinsRejectLosesWithSameVersion() throws Exception {
        seedPending(APPROVE_TARGET);
        int version = currentVersion(APPROVE_TARGET);
        long auditBefore = auditMaxId(APPROVE_TARGET);
        String approver = bearer("clerk-a");
        String rejecter = bearer("clerk-self");

        mockMvc.perform(post(actionUrl(APPROVE_TARGET, "approve"))
                        .header("Authorization", approver)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionId")
                        .value(String.valueOf(APPROVE_TARGET)))
                .andExpect(jsonPath("$.outcome").value("verified"));

        String loserBody = mockMvc.perform(post(actionUrl(APPROVE_TARGET, "reject"))
                        .header("Authorization", rejecter)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody(version)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").exists())
                .andExpect(jsonPath("$.message").exists())
                .andReturn().getResponse().getContentAsString();

        assertThat(loserBody)
                .as("losing reject must carry no decision payload (no silent overwrite)")
                .doesNotContain("\"outcome\"");
        assertThat(statusOf(APPROVE_TARGET))
                .as("one transition only: pending -> verified")
                .isEqualTo("verified");
        assertThat(currentVersion(APPROVE_TARGET))
                .as("version must advance exactly once")
                .isEqualTo(version + 1);

        List<Map<String, Object>> fresh = auditSince(APPROVE_TARGET, auditBefore);
        assertThat(fresh)
                .as("ledger must hold one decision plus one conflict, nothing more")
                .hasSize(2);
        assertThat(fresh.stream()
                .filter(row -> "verified".equals(row.get("NEW_STATUS"))).count())
                .as("exactly one decision event may record the verified outcome")
                .isEqualTo(1);
    }

    @Test
    void rejectWinsApproveLosesWithSameVersion() throws Exception {
        seedPending(REJECT_TARGET);
        int version = currentVersion(REJECT_TARGET);
        long auditBefore = auditMaxId(REJECT_TARGET);
        String approver = bearer("clerk-a");
        String rejecter = bearer("clerk-self");

        mockMvc.perform(post(actionUrl(REJECT_TARGET, "reject"))
                        .header("Authorization", rejecter)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody(version)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionId")
                        .value(String.valueOf(REJECT_TARGET)))
                .andExpect(jsonPath("$.outcome").value("rejected"));

        String loserBody = mockMvc.perform(post(actionUrl(REJECT_TARGET, "approve"))
                        .header("Authorization", approver)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").exists())
                .andExpect(jsonPath("$.message").exists())
                .andReturn().getResponse().getContentAsString();

        assertThat(loserBody)
                .as("losing approve must carry no decision payload (no silent overwrite)")
                .doesNotContain("\"outcome\"");
        assertThat(statusOf(REJECT_TARGET))
                .as("one transition only: pending -> rejected")
                .isEqualTo("rejected");
        assertThat(currentVersion(REJECT_TARGET))
                .as("version must advance exactly once")
                .isEqualTo(version + 1);

        List<Map<String, Object>> fresh = auditSince(REJECT_TARGET, auditBefore);
        assertThat(fresh)
                .as("ledger must hold one decision plus one conflict, nothing more")
                .hasSize(2);
        assertThat(fresh.stream()
                .filter(row -> "rejected".equals(row.get("NEW_STATUS"))).count())
                .as("exactly one decision event may record the rejected outcome")
                .isEqualTo(1);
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

    private int currentVersion(long memberId) {
        Integer version = jdbcTemplate.queryForObject("SELECT version"
                + " FROM member_verification_status WHERE member_id = ?",
                Integer.class, memberId);
        return version == null ? 0 : version;
    }

    private long auditMaxId(long memberId) {
        Long max = jdbcTemplate.queryForObject("SELECT COALESCE(MAX(id), 0)"
                + " FROM member_audit_events WHERE subject_member_id = ?",
                Long.class, memberId);
        return max == null ? 0 : max;
    }

    private List<Map<String, Object>> auditSince(long memberId, long beforeMaxId) {
        return jdbcTemplate.queryForList("SELECT event_type, new_status, outcome"
                + " FROM member_audit_events"
                + " WHERE subject_member_id = ? AND id > ? ORDER BY id",
                memberId, beforeMaxId);
    }
}
