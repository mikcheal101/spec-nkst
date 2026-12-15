package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.ArrayList;
import java.util.List;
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
 * T037 (US4): resubmit after rejection opens a new pending version with history kept.
 *
 * <p>Covers spec.md FR-011 (a rejected member resubmits corrected details and
 * the system creates a new pending review with a new version while preserving
 * history) and quickstart Scenario 8 (resubmit returns a new version, the old
 * submission keeps its history, the queue shows the new pending version only).
 * A rejected v1 submission is resubmitted via the contract resubmit surface
 * ({@code verification-review.openapi.yaml} {@code POST
 * /api/v1/churches/{churchId}/verifications/{submissionId}/resubmit}): the
 * resubmit must open pending v2, the v1 rejection trail must stay intact in
 * the ledger, the queue must show v2 only, and the single read must show v2.
 *
 * <p>Addressing assumption: {@code submissionId} resolves to the member's
 * current version (the status table is keyed by {@code member_id} per
 * data-model.md) and the resubmit body carries {@code payload} per the
 * contract. If T023 names the resubmit surface differently, update the
 * URL/body helpers only; the new-version-with-history assertions stand.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t037"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewResubmitIT {

    private static final long CHURCH_ID = 1L;
    private static final long MEMBER_ID = 8002L;
    private static final String MEMBER_SUBJECT = "member-8002";
    private static final String STATE_PENDING = "pending_verification";
    private static final String STATE_REJECTED = "rejected";
    private static final String RESUBMIT_BODY =
            "{\"payload\":{\"baptismDate\":\"2026-11-02\",\"parish\":\"Grace Chapel\"}}";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void rejectedV1ResubmitOpensPendingV2WithHistoryKeptAndQueueNewestOnly()
            throws Exception {
        seedRejectedV1(MEMBER_ID);
        long auditBefore = auditMaxId(MEMBER_ID);
        String member = MemberTierFixtures.bearer(
                jwtUtil, MEMBER_SUBJECT, MemberTierFixtures.standardMemberClaims(CHURCH_ID));
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(CHURCH_ID));

        String resubmitBody = mockMvc.perform(post(resubmitUrl(MEMBER_ID))
                        .header("Authorization", member)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(RESUBMIT_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(String.valueOf(MEMBER_ID)))
                .andExpect(jsonPath("$.churchId").value(String.valueOf(CHURCH_ID)))
                .andExpect(jsonPath("$.state").value(STATE_PENDING))
                .andExpect(jsonPath("$.version").value(2))
                .andReturn().getResponse().getContentAsString();

        assertThat(resubmitBody)
                .as("resubmit response must not leak other-church data")
                .doesNotContain("ch_B");
        assertThat(statusOf(MEMBER_ID))
                .as("rejected member must return to pending after resubmit")
                .isEqualTo(STATE_PENDING);
        assertThat(currentVersion(MEMBER_ID))
                .as("resubmit must open pending v2 from rejected v1")
                .isEqualTo(2);

        assertThat(rejectionTrailCount(MEMBER_ID))
                .as("v1 rejection trail must stay intact after resubmit")
                .isGreaterThanOrEqualTo(1);
        assertThat(auditMaxId(MEMBER_ID))
                .as("resubmit must append history, never rewrite it")
                .isGreaterThan(auditBefore);

        MvcResult pendingQueue = mockMvc.perform(get(queueUrl())
                        .param("state", STATE_PENDING)
                        .param("size", "100")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andReturn();

        assertThat(versionsFor(pendingQueue, String.valueOf(MEMBER_ID)))
                .as("queue must show the newest pending version only for the resubmitted member")
                .containsExactly(2);

        MvcResult rejectedQueue = mockMvc.perform(get(queueUrl())
                        .param("state", STATE_REJECTED)
                        .param("size", "100")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andReturn();

        assertThat(versionsFor(rejectedQueue, String.valueOf(MEMBER_ID)))
                .as("rejected v1 must no longer be reviewable once v2 is pending")
                .isEmpty();

        mockMvc.perform(get(singleUrl(MEMBER_ID))
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(String.valueOf(MEMBER_ID)))
                .andExpect(jsonPath("$.state").value(STATE_PENDING))
                .andExpect(jsonPath("$.version").value(2));
    }

    private String queueUrl() {
        return "/api/v1/churches/" + CHURCH_ID + "/verifications";
    }

    private String singleUrl(long memberId) {
        return "/api/v1/churches/" + CHURCH_ID + "/verifications/" + memberId;
    }

    private String resubmitUrl(long memberId) {
        return "/api/v1/churches/" + CHURCH_ID + "/verifications/" + memberId + "/resubmit";
    }

    private List<Integer> versionsFor(MvcResult queue, String memberId) throws Exception {
        JsonNode items = MAPPER.readTree(queue.getResponse().getContentAsString()).get("items");
        List<Integer> versions = new ArrayList<>();
        for (JsonNode item : items) {
            if (memberId.equals(item.get("memberId").asText())) {
                versions.add(item.get("version").asInt());
            }
        }
        return versions;
    }

    private void seedRejectedV1(long memberId) {
        jdbcTemplate.update(
                "DELETE FROM member_verification_status WHERE member_id = ?", memberId);
        jdbcTemplate.update("INSERT INTO member_verification_status"
                + " (member_id, status, effective_at, version)"
                + " VALUES (?, '" + STATE_REJECTED + "', CURRENT_TIMESTAMP, 1)",
                memberId);
        jdbcTemplate.update("INSERT INTO member_audit_events"
                + " (event_type, actor_id, subject_member_id, church_id,"
                + " prior_status, new_status, outcome, reason_text, event_at)"
                + " VALUES ('STATUS_CHANGE', NULL, ?, ?, '"
                + STATE_PENDING + "', '" + STATE_REJECTED
                + "', 'SUCCESS', 'Baptism date is missing from the record.',"
                + " CURRENT_TIMESTAMP)",
                memberId, CHURCH_ID);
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

    private long rejectionTrailCount(long memberId) {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*)"
                + " FROM member_audit_events WHERE subject_member_id = ?"
                + " AND new_status = '" + STATE_REJECTED + "'",
                Long.class, memberId);
        return count == null ? 0 : count;
    }

    private long auditMaxId(long memberId) {
        Long max = jdbcTemplate.queryForObject("SELECT COALESCE(MAX(id), 0)"
                + " FROM member_audit_events WHERE subject_member_id = ?",
                Long.class, memberId);
        return max == null ? 0 : max;
    }
}
