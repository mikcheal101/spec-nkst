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
 * T035 (US4): admin-only revoke of verified status back to pending.
 *
 * <p>Covers spec.md FR-015A (only a church admin revokes verified status to
 * pending; clerks must not) and quickstart Scenario 9 (clerk revoke 403 with
 * state unchanged, admin revoke 200 with state pending and restricted
 * capabilities re-blocked). The revoke path is
 * {@code POST /api/v1/churches/{churchId}/verifications/{submissionId}/revoke}
 * with {@code version}, {@code reason} (10-500 chars) and an
 * {@code Idempotency-Key} per {@code verification-review.openapi.yaml}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t035"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationRevocationIT {

    private static final long CHURCH_ID = 1L;
    private static final long ADMIN_TARGET = 1002L;
    private static final long CLERK_TARGET = 1003L;
    private static final String REASON =
            "New evidence needs a fresh review by the team.";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void adminRevokeVerifiedReturnsPendingAndReblocks() throws Exception {
        seedVerified(ADMIN_TARGET);
        int version = currentVersion(ADMIN_TARGET);
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-a", MemberTierFixtures.adminClaims(CHURCH_ID));

        mockMvc.perform(post(revokeUrl(CHURCH_ID, ADMIN_TARGET))
                        .header("Authorization", admin)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(revokeBody(version)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionId")
                        .value(String.valueOf(ADMIN_TARGET)))
                .andExpect(jsonPath("$.outcome").value("pending_verification"))
                .andExpect(jsonPath("$.version").value(version + 1));

        assertThat(statusOf(ADMIN_TARGET))
                .as("admin revoke must return verified member to pending (re-blocked)")
                .isEqualTo("pending_verification");
        assertThat(currentVersion(ADMIN_TARGET))
                .as("version must advance exactly once on revoke")
                .isEqualTo(version + 1);
    }

    @Test
    void clerkRevokeDeniedWith403AndZeroStateChange() throws Exception {
        seedVerified(CLERK_TARGET);
        int version = currentVersion(CLERK_TARGET);
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(CHURCH_ID));
        long[] before = snapshot();

        String body = mockMvc.perform(post(revokeUrl(CHURCH_ID, CLERK_TARGET))
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(revokeBody(version)))
                .andExpect(status().isForbidden())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("\"code\"");
        assertThat(body).doesNotContain("\"outcome\"");
        assertThat(body).doesNotContain("pending_verification");
        assertThat(statusOf(CLERK_TARGET))
                .as("denied clerk revoke must leave verified state unchanged")
                .isEqualTo("verified");
        assertThat(snapshot())
                .as("denied clerk revoke must leave zero state change")
                .isEqualTo(before);
    }

    @Test
    void crossChurchRevokeDeniedWithZeroLeak() throws Exception {
        seedVerified(ADMIN_TARGET);
        int version = currentVersion(ADMIN_TARGET);
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(CHURCH_ID));
        long[] before = snapshot();

        var result = mockMvc.perform(post(revokeUrl(2L, ADMIN_TARGET))
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(revokeBody(version)))
                .andReturn();

        int denial = result.getResponse().getStatus();
        String body = result.getResponse().getContentAsString();
        assertThat(denial)
                .as("cross-church revoke must fail closed with 403 or 404")
                .isIn(403, 404);
        assertThat(body).doesNotContain("\"outcome\"");
        assertThat(body).doesNotContain(REASON);
        assertThat(body).doesNotContain("\"payload\"");
        assertThat(snapshot())
                .as("denied cross-church revoke must leave zero state change")
                .isEqualTo(before);
    }

    private String revokeUrl(long churchId, long memberId) {
        return "/api/v1/churches/" + churchId + "/verifications/"
                + memberId + "/revoke";
    }

    private String revokeBody(int version) {
        return "{\"version\":" + version + ",\"reason\":\"" + REASON + "\"}";
    }

    private void seedVerified(long memberId) {
        jdbcTemplate.update(
                "DELETE FROM member_verification_status WHERE member_id = ?", memberId);
        jdbcTemplate.update("INSERT INTO member_verification_status"
                + " (member_id, status, effective_at, version)"
                + " VALUES (?, 'verified', CURRENT_TIMESTAMP, 1)",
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
