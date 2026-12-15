package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
 * ASD-STE100: HTTP-level same-key revoke retry must replay byte-identical.
 *
 * <p>The first {@code POST .../revoke} flips verified to pending; repeating
 * the identical request with the same {@code Idempotency-Key} must return
 * the stored success body byte-for-byte with no second write, while an
 * unknown key on the now-pending member must still fail closed with
 * {@code 422 INVALID_TRANSITION}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-revoke-http-replay"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationRevokeHttpReplayTest {

    private static final long CHURCH_ID = 1L;
    private static final long TARGET = 1004L;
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
    void sameKeyRetryReturnsByteIdenticalBodyWithNoSecondWrite() throws Exception {
        seedVerified(TARGET);
        int version = currentVersion(TARGET);
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-a", MemberTierFixtures.adminClaims(CHURCH_ID));
        String key = UUID.randomUUID().toString();
        String payload = revokeBody(version);

        String first = mockMvc.perform(post(revokeUrl(CHURCH_ID, TARGET))
                        .header("Authorization", admin)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String second = mockMvc.perform(post(revokeUrl(CHURCH_ID, TARGET))
                        .header("Authorization", admin)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(second)
                .as("HTTP same-key revoke retry must replay byte-identical body")
                .isEqualTo(first);
        assertThat(currentVersion(TARGET))
                .as("replay must not advance the version a second time")
                .isEqualTo(version + 1);
        assertThat(successAuditRows(TARGET, key))
                .as("replay must not write a second SUCCESS audit row")
                .isEqualTo(1);
    }

    @Test
    void unknownKeyOnPendingMemberStillFailsClosedWith422() throws Exception {
        seedVerified(TARGET);
        int version = currentVersion(TARGET);
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-a", MemberTierFixtures.adminClaims(CHURCH_ID));

        mockMvc.perform(post(revokeUrl(CHURCH_ID, TARGET))
                        .header("Authorization", admin)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(revokeBody(version)))
                .andExpect(status().isOk());

        long auditsBefore = auditCount();
        String body = mockMvc.perform(post(revokeUrl(CHURCH_ID, TARGET))
                        .header("Authorization", admin)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(revokeBody(version + 1)))
                .andExpect(status().isUnprocessableEntity())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("INVALID_TRANSITION");
        assertThat(currentVersion(TARGET))
                .as("unknown-key retry must not move the version")
                .isEqualTo(version + 1);
        assertThat(auditCount())
                .as("unknown-key retry must not write audit rows")
                .isEqualTo(auditsBefore);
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

    private int currentVersion(long memberId) {
        Integer version = jdbcTemplate.queryForObject("SELECT version"
                + " FROM member_verification_status WHERE member_id = ?",
                Integer.class, memberId);
        return version == null ? 0 : version;
    }

    private int successAuditRows(long memberId, String key) {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*)"
                + " FROM member_audit_events WHERE subject_member_id = ?"
                + " AND event_type = 'STATUS_CHANGE' AND outcome = 'SUCCESS'"
                + " AND idempotency_key = ?", Long.class, memberId, key);
        return count == null ? 0 : count.intValue();
    }

    private long auditCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events", Long.class);
        return count == null ? 0 : count;
    }
}
