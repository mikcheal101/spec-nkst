package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.application.service.MemberVerificationService;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.Map;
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
 * ASD-STE100 branch closeout for the verification review lifecycle.
 *
 * <p>Pushes LegacyDecisions, ResubmitService, the exception handler, the legacy controller,
 * and the facade toward the 95% branch gate: pending-v1 resubmit to v2 with history kept, supersede newest-only, scope-less self allow versus
 * non-owner deny, reason trim-then-measure edges, exact envelope codes, and
 * facade delegates. Denials assert preserved history and secret-free bodies.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-closeout"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewBranchCloseoutLifecycleTest {

    private static final long CHURCH_ID = 1L;
    private static final long SELF_MEMBER = 8002L;
    private static final String SELF_SUBJECT = "member-8002";
    private static final String PENDING = "pending_verification";
    private static final String REJECTED = "rejected";
    private static final String EDIT_BODY =
            "{\"payload\":{\"baptismDate\":\"2026-11-02\",\"parish\":\"Grace Chapel\"}}";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired MemberVerificationService verificationService;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void resubmitOpensV2ThenSupersedeToV3WithNewestOnlyAndNonOwnerDenied() throws Exception {
        seedStatus(SELF_MEMBER, REJECTED, 1);
        long before = auditMax(SELF_MEMBER);
        String self = bearer(SELF_SUBJECT, MemberTierFixtures.standardMemberClaims(CHURCH_ID));
        String key = UUID.randomUUID().toString();
        mockMvc.perform(post(resubmitUrl(SELF_MEMBER)).header("Authorization", self)
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                        .content(EDIT_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value(PENDING))
                .andExpect(jsonPath("$.version").value(2));
        assertThat(versionOf(SELF_MEMBER)).isEqualTo(2);
        assertThat(auditMax(SELF_MEMBER)).isGreaterThan(before);
        mockMvc.perform(post(resubmitUrl(SELF_MEMBER)).header("Authorization", self)
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                        .content(EDIT_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        assertThat(versionOf(SELF_MEMBER)).as("replay must not open v3").isEqualTo(2);
        mockMvc.perform(post(resubmitUrl(SELF_MEMBER)).header("Authorization", self)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(EDIT_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(3));
        mockMvc.perform(get(queueUrl()).param("state", PENDING).param("size", "100")
                        .header("Authorization", clerk()).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk()).andExpect(jsonPath(
                        "$.items[?(@.memberId=='" + SELF_MEMBER + "')].version", contains(3)));
        String denied = mockMvc.perform(post(resubmitUrl(SELF_MEMBER))
                        .header("Authorization", clerk())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(EDIT_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("CROSS_CHURCH_DENIED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(denied).doesNotContain("stackTrace", "ch_B", "Grace Chapel");
        assertThat(versionOf(SELF_MEMBER)).as("denied resubmit keeps newest version")
                .isEqualTo(3);
        assertThat(auditMax(SELF_MEMBER)).isGreaterThan(before);
    }

    @Test
    void versionedRejectReasonTrimThenMeasureEdges() throws Exception {
        seedStatus(1002L, PENDING, 1);
        seedStatus(1003L, PENDING, 1);
        seedStatus(1004L, PENDING, 1);
        rejectExpect(1002L, "123456789", "VALIDATION_FAILED");
        rejectExpect(1002L, "   ", "VALIDATION_FAILED");
        rejectExpect(1002L, "", "VALIDATION_FAILED");
        mockMvc.perform(post(actionUrl(1002L, "reject")).header("Authorization", clerk())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(rejectBody(1, "1234567890")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value(REJECTED));
        mockMvc.perform(post(actionUrl(1003L, "reject")).header("Authorization", clerk())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody(1, "r".repeat(500))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value(REJECTED));
        rejectExpect(1004L, "r".repeat(501), "VALIDATION_FAILED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM member_verification_status WHERE member_id = ?",
                String.class, 1004L)).isEqualTo(PENDING);
    }

    @Test
    void exceptionEnvelopesCarryExactCodesWithoutLeak() throws Exception {
        seedStatus(1002L, PENDING, 1);
        seedStatus(3001L, PENDING, 1);
        String noKey = mockMvc.perform(post(actionUrl(1002L, "approve"))
                        .header("Authorization", clerk())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andReturn().getResponse().getContentAsString();
        assertThat(noKey).doesNotContain("stackTrace", "ch_B");
        String stale = mockMvc.perform(post(actionUrl(1002L, "approve"))
                        .header("Authorization", clerk())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":999}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
                .andReturn().getResponse().getContentAsString();
        assertThat(stale).doesNotContain("stackTrace", "ch_B").doesNotContain("\"outcome\"");
        String selfDeny = mockMvc.perform(post(actionUrl(3001L, "approve"))
                        .header("Authorization", clerkSelf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_APPROVAL_DENIED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(selfDeny).doesNotContain("3001", "stackTrace", "ch_B");
        mockMvc.perform(post(actionUrl(999999L, "approve")).header("Authorization", clerk())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get(queueUrl()).header("Authorization",
                        bearer("clerk-b", MemberTierFixtures.clerkClaims(2L))))
                .andExpect(status().isForbidden())
                .andExpect(header().exists("X-Correlation-ID"))
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));
    }

    @Test
    void facadeDelegatesCoverLegacyApproveRejectStatusAndResubmitGuards() throws Exception {
        seedStatus(2001L, PENDING, 1);
        seedStatus(2002L, PENDING, 1);
        seedStatus(2003L, PENDING, 1);
        seedStatus(SELF_MEMBER, REJECTED, 1);
        String admin = bearer("admin-a", MemberTierFixtures.adminClaims(CHURCH_ID));
        String approveKey = UUID.randomUUID().toString();
        String approveBody = "{\"memberId\":2001,\"churchId\":1,"
                + "\"note\":\"Identity confirmed for parish records\","
                + "\"idempotencyKey\":\"" + approveKey + "\"}";
        mockMvc.perform(post("/api/v1/members/verification/approve").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(approveBody))
                .andExpect(status().isOk()).andExpect(jsonPath("$.newStatus").value("verified"))
                .andExpect(jsonPath("$.note").value("Identity confirmed for parish records"));
        mockMvc.perform(post("/api/v1/members/verification/approve").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(approveBody))
                .andExpect(status().isOk()).andExpect(jsonPath("$.newStatus").value("verified"));
        mockMvc.perform(post("/api/v1/members/verification/approve").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(legacyBody(2002L, null)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.newStatus").value("verified"))
                .andExpect(jsonPath("$.note").doesNotExist());
        mockMvc.perform(post("/api/v1/members/verification/approve").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(legacyBody(2002L, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
        mockMvc.perform(post("/api/v1/members/verification/reject").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(legacyRejectBody(2003L, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
        mockMvc.perform(post("/api/v1/members/verification/reject").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(legacyRejectBody(2003L, "National ID photo is unreadable")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.newStatus").value(REJECTED));
        String self = bearer(SELF_SUBJECT, MemberTierFixtures.standardMemberClaims(CHURCH_ID));
        mockMvc.perform(get("/api/v1/members/me/verification/status")
                        .header("Authorization", self))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resubmitAction").value(true));
        mockMvc.perform(post("/api/v1/members/me/verification/resubmit")
                        .header("Authorization", self)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"profileData\":\"oops\",\"idempotencyKey\":\"k-"
                                + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
        assertThatThrownBy(() -> verificationService.resubmit(null, Map.of(), null, "k"))
                .isInstanceOf(MemberVerificationService.VerificationValidationException.class);
        assertThatThrownBy(() -> verificationService.resubmit(SELF_MEMBER, Map.of(), null, " "))
                .isInstanceOf(MemberVerificationService.VerificationValidationException.class);
        assertThatThrownBy(
                () -> verificationService.resubmitReview(SELF_MEMBER, CHURCH_ID, Map.of(), null))
                .isInstanceOf(MemberVerificationService.VerificationBadRequestException.class);
    }

    private void rejectExpect(long memberId, String reason, String code) throws Exception {
        String body = mockMvc.perform(post(actionUrl(memberId, "reject"))
                        .header("Authorization", clerk())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody(1, reason)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value(code))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("stackTrace", "ch_B");
    }

    private String bearer(String subject, Map<String, Object> claims) {
        return MemberTierFixtures.bearer(jwtUtil, subject, claims);
    }

    private String clerk() {
        return bearer("clerk-a", MemberTierFixtures.clerkClaims(CHURCH_ID));
    }

    private String clerkSelf() {
        return bearer("clerk-self", MemberTierFixtures.clerkClaims(CHURCH_ID));
    }

    private String actionUrl(long memberId, String action) {
        return "/api/v1/churches/" + CHURCH_ID + "/verifications/" + memberId + "/" + action;
    }

    private String resubmitUrl(long memberId) {
        return actionUrl(memberId, "resubmit");
    }

    private String queueUrl() {
        return "/api/v1/churches/" + CHURCH_ID + "/verifications";
    }

    private String rejectBody(int version, String reason) {
        return "{\"version\":" + version + ",\"reasons\":[\"" + reason + "\"]}";
    }

    private String legacyBody(long memberId, String note) {
        String body = "{\"memberId\":" + memberId + ",\"churchId\":1,";
        if (note != null) {
            body += "\"note\":\"" + note + "\",";
        }
        return body + "\"idempotencyKey\":\"" + UUID.randomUUID() + "\"}";
    }

    private String legacyRejectBody(long memberId, String reason) {
        String reasons = reason == null ? "[]" : "[\"" + reason + "\"]";
        return "{\"memberId\":" + memberId + ",\"churchId\":1,\"reasons\":" + reasons
                + ",\"correctionSteps\":[],\"idempotencyKey\":\"" + UUID.randomUUID() + "\"}";
    }

    private void seedStatus(long memberId, String state, int version) {
        jdbcTemplate.update("DELETE FROM member_verification_status WHERE member_id = ?",
                memberId);
        jdbcTemplate.update("INSERT INTO member_verification_status"
                + " (member_id, status, effective_at, version) VALUES (?, ?, CURRENT_TIMESTAMP, ?)",
                memberId, state, version);
    }

    private int versionOf(long memberId) {
        Integer version = jdbcTemplate.queryForObject(
                "SELECT version FROM member_verification_status WHERE member_id = ?",
                Integer.class, memberId);
        return version == null ? 0 : version;
    }

    private long auditMax(long memberId) {
        Long max = jdbcTemplate.queryForObject("SELECT COALESCE(MAX(id), 0)"
                + " FROM member_audit_events WHERE subject_member_id = ?", Long.class, memberId);
        return max == null ? 0 : max;
    }
}
