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
 * T034 (US4): gating permit on verified and deny on pending.
 *
 * <p>Covers spec.md US4 (unlock member capabilities upon approval) and FR-015
 * (the review decision updates verification and feature-gating state
 * atomically). An approved member calls a tier-restricted capability and must
 * be granted (200); a still-pending member calls the same capability and must
 * fail closed (403) with the pending status intact.
 *
 * <p>Expected state: the grant test FAILS until T039 wires the atomic gating
 * update (approve currently flips verification status but leaves the member
 * tier untouched, so the tier guard still denies). The pending-denial test
 * already holds.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t034"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationGatingIT {

    private static final long CHURCH_ID = 1L;
    private static final long APPROVED_TARGET = 2001L;
    private static final long PENDING_TARGET = 2002L;

    private static final String APPROVED_SUBJECT = "gating-approved";
    private static final String PENDING_SUBJECT = "gating-pending";
    private static final String ADMIN_SUBJECT = "gating-admin";

    private static final String APPROVE_URL = "/api/v1/members/verification/approve";
    private static final String RESTRICTED_URL = "/api/v1/contributions/c-gating-1";
    private static final String RESOURCE_ID = "c-gating-1";

    private static final String STATE_PENDING = "pending_verification";
    private static final String STATE_VERIFIED = "verified";
    private static final String TIER_STANDARD = "STANDARD_MEMBER";

    private static final String DENIAL_CODE = "AUTHZ_FORBIDDEN";
    private static final String DENIAL_MESSAGE = "Access denied";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
        linkMember(APPROVED_TARGET, APPROVED_SUBJECT);
        linkMember(PENDING_TARGET, PENDING_SUBJECT);
        seedPending(APPROVED_TARGET);
        seedPending(PENDING_TARGET);
    }

    @Test
    void approvedMemberPassesRestrictedCapability() throws Exception {
        approve(APPROVED_TARGET);

        assertThat(statusOf(APPROVED_TARGET))
                .as("approve must move the member to verified")
                .isEqualTo(STATE_VERIFIED);

        mockMvc.perform(get(RESTRICTED_URL)
                        .header("Authorization", memberBearer(APPROVED_SUBJECT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(RESOURCE_ID));
    }

    @Test
    void pendingMemberDeniedRestrictedCapabilityWithStatusIntact() throws Exception {
        String body = mockMvc.perform(get(RESTRICTED_URL)
                        .header("Authorization", memberBearer(PENDING_SUBJECT)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(DENIAL_CODE))
                .andExpect(jsonPath("$.message").value(DENIAL_MESSAGE))
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("pending denial must disclose no status or tier detail")
                .doesNotContain(STATE_PENDING)
                .doesNotContain(STATE_VERIFIED)
                .doesNotContain(TIER_STANDARD);
        assertThat(statusOf(PENDING_TARGET))
                .as("denied pending member must keep the pending status")
                .isEqualTo(STATE_PENDING);
        assertThat(tierOf(PENDING_TARGET))
                .as("denied pending member must keep the standard tier")
                .isEqualTo(TIER_STANDARD);
    }

    private void approve(long memberId) throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, ADMIN_SUBJECT, MemberTierFixtures.adminClaims(CHURCH_ID));
        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":" + memberId + ",\"churchId\":" + CHURCH_ID
                                + ",\"idempotencyKey\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priorStatus").value(STATE_PENDING))
                .andExpect(jsonPath("$.newStatus").value(STATE_VERIFIED));
    }

    private String memberBearer(String subject) {
        return MemberTierFixtures.bearer(
                jwtUtil, subject, MemberTierFixtures.standardMemberClaims(CHURCH_ID));
    }

    private void linkMember(long memberId, String subject) {
        jdbcTemplate.update("UPDATE members SET user_id = ? WHERE id = ?",
                MemberTierFixtures.uidFor(subject), memberId);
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

    private String tierOf(long memberId) {
        return jdbcTemplate.queryForObject("SELECT tier FROM members WHERE id = ?",
                String.class, memberId);
    }
}
