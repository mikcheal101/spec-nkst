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
import org.springframework.test.web.servlet.MvcResult;

/**
 * T028+T029 (US3): self-approval and cross-church decision denial.
 *
 * <p>Covers spec.md FR-013 (reviewer who is the submitting member is
 * rejected fail-closed) and FR-014 (cross-church and unauthenticated
 * decision requests fail closed with no state change and no data leak)
 * plus SC-005 (100% of self-approval attempts blocked). The clerk-self
 * principal owns member row 3001, so approving or rejecting submission
 * 3001 as clerk-self is self-approval and must read 403. A church-1
 * clerk deciding through the church-2 path is a cross-church IDOR
 * attempt and must read 403 or 404 per
 * {@code verification-review.openapi.yaml}. Every denial leaves member,
 * verification, and audit rows untouched and leaks no submission data.
 *
 * <p>RED: T031 (self-approval and scope enforcement) is not built, so
 * the self-approval and cross-church assertions fail until it lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t028-t029"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewSecurityIT {

    private static final long OWN_CHURCH_ID = 1L;
    private static final long FOREIGN_CHURCH_ID = 2L;
    private static final long SELF_MEMBER_ID = 3001L;
    private static final String SELF_SUBJECT = "clerk-self";
    private static final String OWN_CLERK_SUBJECT = "clerk-a";
    private static final String STATE_PENDING = "pending_verification";
    private static final String REJECT_REASON =
            "Baptism date is missing from the record.";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
        seedPending(SELF_MEMBER_ID);
    }

    @Test
    void selfApproveDeniedWithZeroStateChange() throws Exception {
        String self = bearer(SELF_SUBJECT);
        int version = currentVersion(SELF_MEMBER_ID);
        long[] before = snapshot();

        String body = mockMvc.perform(post(approveUrl(OWN_CHURCH_ID, SELF_MEMBER_ID))
                        .header("Authorization", self)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.message").isString())
                .andReturn().getResponse().getContentAsString();

        assertNoDecisionLeak(body);
        assertThat(statusOf(SELF_MEMBER_ID))
                .as("denied self-approval must leave the submission pending")
                .isEqualTo(STATE_PENDING);
        assertThat(currentVersion(SELF_MEMBER_ID))
                .as("denied self-approval must not advance the version")
                .isEqualTo(version);
        assertThat(snapshot())
                .as("denied self-approval must leave zero state change")
                .isEqualTo(before);
    }

    @Test
    void selfRejectDeniedWithZeroStateChange() throws Exception {
        String self = bearer(SELF_SUBJECT);
        int version = currentVersion(SELF_MEMBER_ID);
        long[] before = snapshot();

        String body = mockMvc.perform(post(rejectUrl(OWN_CHURCH_ID, SELF_MEMBER_ID))
                        .header("Authorization", self)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody(version)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.message").isString())
                .andReturn().getResponse().getContentAsString();

        assertNoDecisionLeak(body);
        assertThat(statusOf(SELF_MEMBER_ID))
                .as("denied self-reject must leave the submission pending")
                .isEqualTo(STATE_PENDING);
        assertThat(snapshot())
                .as("denied self-reject must leave zero state change")
                .isEqualTo(before);
    }

    @Test
    void crossChurchDecisionDeniedWithZeroLeak() throws Exception {
        String clerk = bearer(OWN_CLERK_SUBJECT);
        int version = currentVersion(SELF_MEMBER_ID);
        long[] before = snapshot();

        MvcResult result = mockMvc.perform(post(approveUrl(FOREIGN_CHURCH_ID, SELF_MEMBER_ID))
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .andReturn();

        int denial = result.getResponse().getStatus();
        assertThat(denial)
                .as("cross-church decision must fail closed with 403 or 404 per contract")
                .isIn(403, 404);

        String body = result.getResponse().getContentAsString();
        assertThat(body).contains("\"code\"");
        assertNoDecisionLeak(body);
        assertThat(body).doesNotContain(String.valueOf(SELF_MEMBER_ID));
        assertThat(snapshot())
                .as("denied cross-church decision must leave zero state change")
                .isEqualTo(before);
    }

    @Test
    void unauthenticatedDecisionDeniedWithZeroStateChange() throws Exception {
        long[] before = snapshot();

        mockMvc.perform(post(approveUrl(OWN_CHURCH_ID, SELF_MEMBER_ID))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":1}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.message").isString());

        assertThat(snapshot())
                .as("unauthenticated decision must leave zero state change")
                .isEqualTo(before);
    }

    @Test
    void deniedDecisionsLeaveNoAuditConfusion() throws Exception {
        String self = bearer(SELF_SUBJECT);
        String clerk = bearer(OWN_CLERK_SUBJECT);
        int version = currentVersion(SELF_MEMBER_ID);
        long auditBefore = auditCount();
        long statusBefore = statusCount();

        mockMvc.perform(post(approveUrl(OWN_CHURCH_ID, SELF_MEMBER_ID))
                        .header("Authorization", self)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .andReturn();
        mockMvc.perform(post(rejectUrl(OWN_CHURCH_ID, SELF_MEMBER_ID))
                        .header("Authorization", self)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody(version)))
                .andReturn();
        mockMvc.perform(post(approveUrl(FOREIGN_CHURCH_ID, SELF_MEMBER_ID))
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .andReturn();

        assertThat(auditCount())
                .as("denied decisions must append no audit rows for any church")
                .isEqualTo(auditBefore);
        assertThat(statusCount())
                .as("denied decisions must not touch verification state")
                .isEqualTo(statusBefore);
    }

    private void assertNoDecisionLeak(String body) {
        assertThat(body).doesNotContain("\"outcome\"");
        assertThat(body.toLowerCase()).doesNotContain("verified");
        assertThat(body).doesNotContain("\"state\"");
        assertThat(body).doesNotContain("\"payload\"");
    }

    private String approveUrl(long churchId, long submissionId) {
        return "/api/v1/churches/" + churchId + "/verifications/"
                + submissionId + "/approve";
    }

    private String rejectUrl(long churchId, long submissionId) {
        return "/api/v1/churches/" + churchId + "/verifications/"
                + submissionId + "/reject";
    }

    private String rejectBody(int version) {
        return "{\"version\":" + version + ",\"reasons\":[\"" + REJECT_REASON + "\"]}";
    }

    private String bearer(String subject) {
        return MemberTierFixtures.bearer(
                jwtUtil, subject, MemberTierFixtures.clerkClaims(OWN_CHURCH_ID));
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
