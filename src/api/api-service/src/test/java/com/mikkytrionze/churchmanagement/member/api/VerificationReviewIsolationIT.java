package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
 * T010 (US1): cross-church queue denial with zero data leak.
 *
 * <p>Covers spec.md FR-014 (cross-church queue and decision requests fail
 * closed with no state change and no data leak) and SC-002 (zero cross-church
 * records visible or decidable by unauthorized reviewers). A clerk of Church A
 * requests the Church B queue and a Church B submission by direct identifier.
 * Each request fails closed with the exact contract code (403
 * {@code AUTHZ_FORBIDDEN} for the scoped queue read, 403 or 404 for the
 * direct identifier read per {@code verification-review.openapi.yaml}), the
 * response holds no Church B data, and no state change or audit side-effect
 * confusion occurs.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t010"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewIsolationIT {

    private static final String FOREIGN_QUEUE_URL = "/api/v1/churches/2/verifications";
    private static final String FOREIGN_SUBMISSION_URL =
            "/api/v1/churches/2/verifications/sub_church_b_001";

    private static final String FORBIDDEN_CODE = "AUTHZ_FORBIDDEN";
    private static final String FORBIDDEN_MESSAGE = "Access denied";
    private static final String NOT_FOUND_CODE = "NOT_FOUND";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void crossChurchQueueReadDeniedWithZeroLeakAndZeroStateChange() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));
        long[] before = snapshot();

        String body = mockMvc.perform(get(FOREIGN_QUEUE_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(FORBIDDEN_CODE))
                .andExpect(jsonPath("$.message").value(FORBIDDEN_MESSAGE))
                .andExpect(jsonPath("$.items").doesNotExist())
                .andExpect(jsonPath("$.total").doesNotExist())
                .andExpect(jsonPath("$.page").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("ch_B");
        assertThat(body).doesNotContain("sub_church_b");
        assertThat(body).doesNotContain("\"items\"");
        assertThat(body).doesNotContain("\"memberId\"");
        assertThat(snapshot())
                .as("denied cross-church queue read must leave zero state change")
                .isEqualTo(before);
    }

    @Test
    void crossChurchDirectSubmissionReadDeniedWithZeroLeak() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));
        long[] before = snapshot();

        MvcResult result = mockMvc.perform(get(FOREIGN_SUBMISSION_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        int denial = result.getResponse().getStatus();
        assertThat(denial)
                .as("direct cross-church read must fail closed with 403 or 404 per contract")
                .isIn(403, 404);

        String body = result.getResponse().getContentAsString();
        assertThat(body).contains("\"code\"");
        if (denial == 403) {
            assertThat(body).contains(FORBIDDEN_CODE);
            assertThat(body).contains(FORBIDDEN_MESSAGE);
        } else {
            assertThat(body).contains(NOT_FOUND_CODE);
        }
        assertThat(body).doesNotContain("sub_church_b_001");
        assertThat(body).doesNotContain("ch_B");
        assertThat(body).doesNotContain("\"state\"");
        assertThat(body).doesNotContain("\"version\"");
        assertThat(body).doesNotContain("\"payload\"");
        assertThat(snapshot())
                .as("denied direct cross-church read must leave zero state change")
                .isEqualTo(before);
    }

    @Test
    void deniedCrossChurchReadsLeaveNoAuditSideEffectConfusion() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));
        long auditBefore = auditCount();
        long statusBefore = statusCount();

        mockMvc.perform(get(FOREIGN_QUEUE_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andReturn();
        mockMvc.perform(get(FOREIGN_SUBMISSION_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        assertThat(auditCount())
                .as("denied cross-church reads must not append audit rows for a foreign church")
                .isEqualTo(auditBefore);
        assertThat(statusCount())
                .as("denied cross-church reads must not touch verification state")
                .isEqualTo(statusBefore);
    }

    private long[] snapshot() {
        return new long[] {memberCount(), statusCount(), auditCount()};
    }

    private long memberCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members", Long.class);
        return count == null ? 0 : count;
    }

    private long statusCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_verification_status", Long.class);
        return count == null ? 0 : count;
    }

    private long auditCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events", Long.class);
        return count == null ? 0 : count;
    }
}
