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
 * T038 (US4): post-decision restricted request reflects the newest state.
 *
 * <p>Covers spec.md FR-015 (gating state updates atomically with the review
 * decision) and US4 scenario 7 (no stale-cache permit). Approving a pending
 * member then calling the restricted capability at once must permit (200
 * with {@code granted: true}); rejecting a second pending member then
 * calling at once must deny (403 {@code STATUS_GATED}). A cached permit
 * must never survive the decision.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t038"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationGatingFreshnessIT {

    private static final long CHURCH_ID = 1L;
    private static final long APPROVE_TARGET = 8002L;
    private static final long REJECT_TARGET = 8001L;
    private static final String REJECT_REASON =
            "Baptism date is missing from the record.";
    private static final String ACCESS_URL = "/api/v1/members/me/verification/access";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void approveThenRestrictedCallPermitsAtOnce() throws Exception {
        seedPending(APPROVE_TARGET);
        int version = currentVersion(APPROVE_TARGET);
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(CHURCH_ID));

        mockMvc.perform(post(actionUrl(APPROVE_TARGET, "approve"))
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("verified"));

        String member = MemberTierFixtures.bearer(jwtUtil, "member-8002",
                MemberTierFixtures.verifiedCommunicantClaims(CHURCH_ID));

        mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody(CHURCH_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").value(true))
                .andExpect(jsonPath("$.status").value("verified"));
    }

    @Test
    void rejectThenRestrictedCallDeniesAtOnceWithNoCachedPermit() throws Exception {
        ensureMemberRow(REJECT_TARGET, "fresh-reject-member");
        seedPending(REJECT_TARGET);
        int version = currentVersion(REJECT_TARGET);
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(CHURCH_ID));

        mockMvc.perform(post(actionUrl(REJECT_TARGET, "reject"))
                        .header("Authorization", clerk)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody(version)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("rejected"));

        String member = MemberTierFixtures.bearer(jwtUtil, "fresh-reject-member",
                MemberTierFixtures.standardMemberClaims(CHURCH_ID));

        String body = mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody(CHURCH_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("STATUS_GATED"))
                .andExpect(jsonPath("$.currentStatus").value("rejected"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("\"granted\":true");
    }

    private String actionUrl(long memberId, String action) {
        return "/api/v1/churches/" + CHURCH_ID + "/verifications/"
                + memberId + "/" + action;
    }

    private String accessBody(long churchId) {
        return "{\"feature\":\"contributions\",\"churchId\":" + churchId + "}";
    }

    private String rejectBody(int version) {
        return "{\"version\":" + version + ",\"reasons\":[\"" + REJECT_REASON + "\"]}";
    }

    private void ensureMemberRow(long memberId, String subject) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members WHERE id = ?", Long.class, memberId);
        if (count != null && count > 0) {
            jdbcTemplate.update("UPDATE members SET user_id = ? WHERE id = ?",
                    MemberTierFixtures.uidFor(subject), memberId);
            return;
        }
        jdbcTemplate.update("INSERT INTO members (id, tel, first_name, last_name,"
                + " gender, church_id, tier, tier_version, suspended, revoked,"
                + " is_baptised, is_admin, user_id, deleted)"
                + " VALUES (?, ?, 'Fresh', 'Reject', 'MALE', ?, 'STANDARD_MEMBER',"
                + " 1, FALSE, FALSE, FALSE, FALSE, ?, FALSE)",
                memberId, "+234700" + memberId, CHURCH_ID,
                MemberTierFixtures.uidFor(subject));
    }

    private void seedPending(long memberId) {
        jdbcTemplate.update(
                "DELETE FROM member_verification_status WHERE member_id = ?", memberId);
        jdbcTemplate.update("INSERT INTO member_verification_status"
                + " (member_id, status, effective_at, version)"
                + " VALUES (?, 'pending_verification', CURRENT_TIMESTAMP, 1)",
                memberId);
    }

    private int currentVersion(long memberId) {
        Integer version = jdbcTemplate.queryForObject("SELECT version"
                + " FROM member_verification_status WHERE member_id = ?",
                Integer.class, memberId);
        return version == null ? 0 : version;
    }
}
