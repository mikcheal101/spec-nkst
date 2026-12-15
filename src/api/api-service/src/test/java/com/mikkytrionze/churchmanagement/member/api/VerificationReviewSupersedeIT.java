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
 * T024 (US2): mid-review edit supersedes the open review.
 *
 * <p>Covers spec.md FR-011A (each member edit to baptism or communicant
 * details during an open review creates a new pending version that supersedes
 * the open review; the reviewer reviews the newest version only; history
 * stays intact). A pending v1 submission is edited via the contract resubmit
 * surface ({@code verification-review.openapi.yaml} {@code POST
 * /api/v1/churches/{churchId}/verifications/{submissionId}/resubmit}): the
 * edit must open pending v2, the queue must show v2 only (no v1 row remains
 * reviewable), the single read must show v2, and the audit ledger must keep
 * the v1 trail while appending the supersede event.
 *
 * <p>Addressing assumption: {@code submissionId} resolves to the member's
 * current pending version (the status table is keyed by {@code member_id}
 * per data-model.md) and the resubmit body carries {@code payload} per the
 * contract. If T025 names the edit surface differently, update the URL/body
 * helpers only; the newest-version-only and history assertions stand.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t024"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewSupersedeIT {

    private static final long CHURCH_ID = 1L;
    private static final long MEMBER_ID = 8002L;
    private static final String MEMBER_SUBJECT = "member-8002";
    private static final String STATE_PENDING = "pending_verification";
    private static final String EDIT_BODY =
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
    void midReviewEditSupersedesOpenReviewWithNewestVersionOnlyVisible() throws Exception {
        seedPendingV1(MEMBER_ID);
        long auditBefore = auditMaxId(MEMBER_ID);
        String member = MemberTierFixtures.bearer(
                jwtUtil, MEMBER_SUBJECT, MemberTierFixtures.standardMemberClaims(CHURCH_ID));
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(CHURCH_ID));

        String editBody = mockMvc.perform(post(resubmitUrl(MEMBER_ID))
                        .header("Authorization", member)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EDIT_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(String.valueOf(MEMBER_ID)))
                .andExpect(jsonPath("$.churchId").value(String.valueOf(CHURCH_ID)))
                .andExpect(jsonPath("$.state").value(STATE_PENDING))
                .andExpect(jsonPath("$.version").value(2))
                .andReturn().getResponse().getContentAsString();

        assertThat(editBody)
                .as("supersede response must not leak other-church data")
                .doesNotContain("ch_B");
        assertThat(statusOf(MEMBER_ID))
                .as("member row must stay pending after a mid-review edit")
                .isEqualTo(STATE_PENDING);
        assertThat(currentVersion(MEMBER_ID))
                .as("edit must open pending v2, superseding v1")
                .isEqualTo(2);

        MvcResult queue = mockMvc.perform(get(queueUrl())
                        .param("state", STATE_PENDING)
                        .param("size", "100")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andReturn();

        List<Integer> versions = versionsFor(queue, String.valueOf(MEMBER_ID));
        assertThat(versions)
                .as("queue must show the newest version only for the edited member")
                .containsExactly(2);

        mockMvc.perform(get(singleUrl(MEMBER_ID))
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(String.valueOf(MEMBER_ID)))
                .andExpect(jsonPath("$.state").value(STATE_PENDING))
                .andExpect(jsonPath("$.version").value(2));

        assertThat(auditMaxId(MEMBER_ID))
                .as("supersede must append audit history, never rewrite it")
                .isGreaterThan(auditBefore);
        assertThat(auditCount(MEMBER_ID))
                .as("v1 trail must stay intact alongside the supersede event")
                .isGreaterThanOrEqualTo(auditRowCountBefore(auditBefore, MEMBER_ID) + 1);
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

    private void seedPendingV1(long memberId) {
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

    private long auditCount(long memberId) {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*)"
                + " FROM member_audit_events WHERE subject_member_id = ?",
                Long.class, memberId);
        return count == null ? 0 : count;
    }

    private long auditRowCountBefore(long beforeMaxId, long memberId) {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*)"
                + " FROM member_audit_events WHERE subject_member_id = ? AND id <= ?",
                Long.class, memberId, beforeMaxId);
        return count == null ? 0 : count;
    }
}
