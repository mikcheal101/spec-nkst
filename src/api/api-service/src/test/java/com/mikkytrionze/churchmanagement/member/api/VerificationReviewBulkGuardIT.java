package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
 * T020 (US2): negative test proving no bulk approval path exists.
 *
 * <p>Covers spec.md US2 acceptance scenario 6 and FR-006 (explicit
 * approve or reject on a single submission; no bulk silent approval).
 * Each plausible bulk route receives a bulk array payload and must fail
 * closed with 400, 404, or 405. No verification state changes, no audit
 * rows are appended, and the denial body leaks no submission data.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewBulkGuardIT {

    private static final String BULK_APPROVE_URL = "/api/v1/churches/1/verifications/approve";
    private static final String BULK_ACTION_URL = "/api/v1/churches/1/verifications/bulk-approve";
    private static final String LEGACY_APPROVE_URL = "/api/v1/members/verification/approve";

    private static final String BULK_ARRAY_BODY = """
            [{"submissionId":"sub_001","version":3},\
            {"submissionId":"sub_002","version":3}]
            """;

    private static final String BULK_IDS_BODY = """
            {"submissionIds":["sub_001","sub_002"],"version":3}
            """;

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void bulkApproveCollectionIsRejectedWithZeroStateChange() throws Exception {
        assertBulkRejected(BULK_APPROVE_URL, BULK_ARRAY_BODY);
    }

    @Test
    void bulkApproveActionIsRejectedWithZeroStateChange() throws Exception {
        assertBulkRejected(BULK_ACTION_URL, BULK_IDS_BODY);
    }

    @Test
    void legacyApproveWithBulkArrayIsRejectedWithZeroStateChange() throws Exception {
        assertBulkRejected(LEGACY_APPROVE_URL, BULK_ARRAY_BODY);
    }

    private void assertBulkRejected(String url, String body) throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));
        long[] before = snapshot();

        MvcResult result = mockMvc.perform(post(url)
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", MemberTierFixtures.correlationId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is4xxClientError())
                .andReturn();

        int denial = result.getResponse().getStatus();
        assertThat(denial)
                .as("bulk approval path %s must fail closed with 400, 404, or 405", url)
                .isIn(400, 404, 405);

        String response = result.getResponse().getContentAsString();
        assertThat(response).doesNotContain("sub_001");
        assertThat(response).doesNotContain("sub_002");
        assertThat(response.toLowerCase()).doesNotContain("verified");
        assertThat(snapshot())
                .as("rejected bulk request to %s must leave zero state change", url)
                .isEqualTo(before);
        assertThat(auditCount())
                .as("rejected bulk request to %s must append no audit rows", url)
                .isEqualTo(before[2]);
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
