package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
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
 * T017: approve/reject decision contract for
 * {@code POST /api/v1/churches/{churchId}/verifications/{submissionId}/approve}
 * and {@code .../reject}.
 *
 * <p>Covers spec.md FR-007 (reject needs a 10-500 char reason after trim),
 * FR-008 (decision persists reviewer, outcome, time, reason), FR-009
 * (client supplies one unique {@code Idempotency-Key} per action; a repeat
 * key returns the same outcome), and FR-010 (stale {@code version} is
 * rejected with 409). The contract
 * ({@code verification-review.openapi.yaml}) defines 200/400/409 on approve
 * and 200/400/409/422 on reject; a blank key fails as 400.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t017"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewDecisionContractTest {

    private static final String APPROVE_URL =
            "/api/v1/churches/1/verifications/sub_001/approve";
    private static final String REJECT_URL =
            "/api/v1/churches/1/verifications/sub_002/reject";

    private static final String VALID_REASON = "Baptism date is missing from the record.";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
        seedAliasPendingV3();
    }

    private void seedAliasPendingV3() {
        java.util.List<Long> ids = jdbcTemplate.query(
                "SELECT id FROM members WHERE church_id = ?"
                        + " ORDER BY id ASC LIMIT 2",
                (result, row) -> result.getLong(1), 1L);
        for (Long memberId : ids) {
            jdbcTemplate.update(
                    "DELETE FROM member_verification_status WHERE member_id = ?",
                    memberId);
            jdbcTemplate.update("INSERT INTO member_verification_status"
                    + " (member_id, status, effective_at, version)"
                    + " VALUES (?, ?, CURRENT_TIMESTAMP, ?)",
                    memberId, "pending_verification", 3);
        }
    }

    @Test
    void approveWithCurrentVersionAndKeySucceeds() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", "t017-approve-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionId").value("sub_001"))
                .andExpect(jsonPath("$.outcome").value("verified"))
                .andExpect(jsonPath("$.reviewerId").isString())
                .andExpect(jsonPath("$.decidedAt").isString())
                .andExpect(jsonPath("$.version").isNumber());
    }

    @Test
    void rejectWithValidReasonAndKeySucceeds() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", "t017-reject-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":3,\"reasons\":[\"" + VALID_REASON + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionId").value("sub_002"))
                .andExpect(jsonPath("$.outcome").value("rejected"))
                .andExpect(jsonPath("$.reviewerId").isString())
                .andExpect(jsonPath("$.decidedAt").isString())
                .andExpect(jsonPath("$.version").isNumber())
                .andExpect(jsonPath("$.reasons[0]").value(VALID_REASON));
    }

    @Test
    void staleVersionIsRejectedWithConflict() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", "t017-stale-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":3}"))
                .andExpect(status().isOk());

        String body = mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", "t017-stale-002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.message").isString())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("t017-stale-001");
        assertThat(body).doesNotContain("t017-stale-002");
    }

    @Test
    void repeatIdempotencyKeyReturnsSameOutcome() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        MvcResult first = mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", "t017-replay-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("verified"))
                .andReturn();

        MvcResult second = mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", "t017-replay-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("verified"))
                .andReturn();

        assertThat(second.getResponse().getContentAsString())
                .isEqualTo(first.getResponse().getContentAsString());
    }

    @Test
    void blankIdempotencyKeyIsRejected() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        String body = mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", "")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.message").isString())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("verified");
    }
}
