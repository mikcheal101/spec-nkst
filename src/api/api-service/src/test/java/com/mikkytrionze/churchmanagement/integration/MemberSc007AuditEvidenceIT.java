package com.mikkytrionze.churchmanagement.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;

/**
 * T139 (019-member-mobile-onboarding, SC-007, partial): cross-service evidence that
 * 100% of admin approvals and rejections produce exactly one audit event carrying
 * actor plus time plus reason.
 *
 * <p>Covers the V3 approve and V4 reject transitions end to end:
 *
 * <ul>
 *   <li>Approve ({@code pending_verification} to {@code verified}) writes exactly one
 *       {@code STATUS_CHANGE/SUCCESS} row with the admin {@code actor_id}, a non-null
 *       {@code event_at}, and the approval note inside {@code reason_text}.</li>
 *   <li>Reject ({@code pending_verification} to {@code rejected}) writes exactly one
 *       {@code STATUS_CHANGE/SUCCESS} row with the admin {@code actor_id}, a non-null
 *       {@code event_at}, and the rejection reason inside {@code reason_text}.</li>
 *   <li>Invalid transitions (approve of an already {@code verified} member, reasonless
 *       reject) write zero {@code STATUS_CHANGE} rows and keep the current status.</li>
 * </ul>
 *
 * <p>New file only (T139 constraint): reuses the T050/T093 fixture and bearer shape,
 * asserts no production change. SC-002/SC-003/SC-004 denial-matrix evidence lives in
 * the sibling {@code MemberSc002EvidenceMatrixTest} class.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberSc007AuditEvidenceIT {

    // Redis-backed revocation checks. The real service fails closed when Redis is
    // undeterminable; this context has no Redis, so stub the checks to stay deterministic.
    @MockitoBean
    private TokenRevocationService tokenRevocationService;

    private static final String APPROVE_URL = "/api/v1/members/verification/approve";
    private static final String REJECT_URL = "/api/v1/members/verification/reject";

    private static final long ADMIN_UID = 900L;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;
    @Autowired MemberVerificationStatusRepository verificationStatusRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    private Church church;
    private Member approveTarget;
    private Member rejectTarget;
    private Member verifiedMember;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM member_audit_events");
        verificationStatusRepository.deleteAll();
        jdbcTemplate.execute("DELETE FROM member_profiles");
        jdbcTemplate.execute("DELETE FROM member_media_assets");
        memberRepository.deleteAll();
        churchRepository.deleteAll();

        church = churchRepository.save(Church.builder()
                .name("Audit Evidence Church").address("7 Evidence Row")
                .status("ACTIVE").churchType("PARENT").build());
        approveTarget = saveMember("+234930000101", "audit.approve@example.test", 931L);
        seedStatus(approveTarget.getId(), MemberVerificationStatus.PENDING_VERIFICATION);
        rejectTarget = saveMember("+234930000102", "audit.reject@example.test", 932L);
        seedStatus(rejectTarget.getId(), MemberVerificationStatus.PENDING_VERIFICATION);
        verifiedMember = saveMember("+234930000103", "audit.verified@example.test", 933L);
        seedStatus(verifiedMember.getId(), MemberVerificationStatus.VERIFIED);
    }

    // ------------------------------------------------------------------
    // SC-007: approve writes one audit row with actor plus time plus reason
    // ------------------------------------------------------------------

    @Test
    void approve_writesExactlyOneAuditRowWithActorTimeAndReason() throws Exception {
        String note = "T139 approve note " + UUID.randomUUID();
        String key = "sc007-approve-" + UUID.randomUUID();

        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId":%d,"churchId":%d,"note":"%s","idempotencyKey":"%s"}
                                """.formatted(approveTarget.getId(), church.getId(), note, key)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priorStatus").value("pending_verification"))
                .andExpect(jsonPath("$.newStatus").value("verified"))
                .andExpect(jsonPath("$.actor").value(ADMIN_UID))
                .andExpect(jsonPath("$.effectiveTime").exists());

        Map<String, Object> row = soleStatusChangeRowFor(approveTarget.getId());
        assertThat(row.get("actor_id"))
                .as("approve audit carries the admin actor")
                .isEqualTo(ADMIN_UID);
        assertThat(row.get("event_at"))
                .as("approve audit carries the transition time")
                .isNotNull();
        assertThat(String.valueOf(row.get("reason_text")))
                .as("approve audit carries the approval reason")
                .contains(note);
        assertThat(row.get("prior_status")).isEqualTo("pending_verification");
        assertThat(row.get("new_status")).isEqualTo("verified");
        assertThat(row.get("outcome")).isEqualTo("SUCCESS");
    }

    // ------------------------------------------------------------------
    // SC-007: reject writes one audit row with actor plus time plus reason
    // ------------------------------------------------------------------

    @Test
    void reject_writesExactlyOneAuditRowWithActorTimeAndReason() throws Exception {
        String reason = "T139 rejection reason " + UUID.randomUUID();
        String correctionStep = "T139 correction step " + UUID.randomUUID();
        String key = "sc007-reject-" + UUID.randomUUID();

        mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId":%d,"churchId":%d,"reasons":["%s"],
                                 "correctionSteps":["%s"],"idempotencyKey":"%s"}
                                """.formatted(rejectTarget.getId(), church.getId(),
                                reason, correctionStep, key)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priorStatus").value("pending_verification"))
                .andExpect(jsonPath("$.newStatus").value("rejected"))
                .andExpect(jsonPath("$.reasons[0]").value(reason))
                .andExpect(jsonPath("$.actor").value(ADMIN_UID))
                .andExpect(jsonPath("$.effectiveTime").exists());

        Map<String, Object> row = soleStatusChangeRowFor(rejectTarget.getId());
        assertThat(row.get("actor_id"))
                .as("reject audit carries the admin actor")
                .isEqualTo(ADMIN_UID);
        assertThat(row.get("event_at"))
                .as("reject audit carries the transition time")
                .isNotNull();
        assertThat(String.valueOf(row.get("reason_text")))
                .as("reject audit carries the rejection reason")
                .contains(reason);
        assertThat(row.get("prior_status")).isEqualTo("pending_verification");
        assertThat(row.get("new_status")).isEqualTo("rejected");
        assertThat(row.get("outcome")).isEqualTo("SUCCESS");
    }

    // ------------------------------------------------------------------
    // SC-007 negative cells: rejected transitions write zero audit rows
    // ------------------------------------------------------------------

    @Test
    void invalidApproveOnVerified_writesZeroAuditAndKeepsStatus() throws Exception {
        long auditBefore = statusChangeCountFor(verifiedMember.getId());

        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId":%d,"churchId":%d,"idempotencyKey":"sc007-invalid-%s"}
                                """.formatted(verifiedMember.getId(), church.getId(),
                                UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"))
                .andExpect(jsonPath("$.currentStatus").value("verified"));

        assertThat(statusChangeCountFor(verifiedMember.getId()))
                .as("rejected transition records zero STATUS_CHANGE side effects")
                .isEqualTo(auditBefore);
        assertThat(currentStatusOf(verifiedMember.getId()))
                .as("invalid verified-to-verified move keeps the current status")
                .isEqualTo("verified");
    }

    @Test
    void reasonlessReject_writesZeroStatusChangeAndKeepsPending() throws Exception {
        long auditBefore = statusChangeCountFor(rejectTarget.getId());

        mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId":%d,"churchId":%d,"reasons":[],
                                 "idempotencyKey":"sc007-reasonless-%s"}
                                """.formatted(rejectTarget.getId(), church.getId(),
                                UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        assertThat(statusChangeCountFor(rejectTarget.getId()))
                .as("reasonless rejection records zero STATUS_CHANGE rows")
                .isEqualTo(auditBefore);
        assertThat(currentStatusOf(rejectTarget.getId()))
                .as("failed rejection keeps pending_verification")
                .isEqualTo("pending_verification");
    }

    // ------------------------------------------------------------------
    // Helpers (T050/T093 fixture shape; no production impact)
    // ------------------------------------------------------------------

    private Member saveMember(String tel, String email, long userId) {
        return memberRepository.save(Member.builder()
                .tel(tel).firstName("Audit").lastName("Evidence" + userId).middleName("T")
                .emailAddress(email).gender(Gender.FEMALE)
                .church(church).userId(userId).build());
    }

    private void seedStatus(Long memberId, String statusValue) {
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(memberId)
                .status(statusValue)
                .effectiveAt(LocalDateTime.now()).actorId(10L).build());
    }

    private long statusChangeCountFor(long memberId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events"
                        + " WHERE subject_member_id = ? AND event_type = 'STATUS_CHANGE'",
                Long.class, memberId);
        return count == null ? 0 : count;
    }

    private Map<String, Object> soleStatusChangeRowFor(long memberId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT * FROM member_audit_events"
                        + " WHERE subject_member_id = ? AND event_type = 'STATUS_CHANGE'",
                memberId);
        assertThat(rows)
                .as("exactly one STATUS_CHANGE audit row per admin transition")
                .hasSize(1);
        Map<String, Object> lowered = new HashMap<>();
        rows.get(0).forEach((key, value) -> lowered.put(key.toLowerCase(), value));
        return lowered;
    }

    private String currentStatusOf(long memberId) {
        List<String> rows = jdbcTemplate.queryForList(
                "SELECT status FROM member_verification_status WHERE member_id = ?",
                String.class, memberId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String adminToken() {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", ADMIN_UID);
        claims.put("churchId", church.getId());
        claims.put("perm_epoch", 0L);
        claims.put("jti", "jti-" + UUID.randomUUID());
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", List.of("ROLE_ADMIN", "MEMBERS:READ", "MEMBERS:UPDATE"));
        return jwtUtil.generateToken("sc007.admin", 3_600_000L, "access", claims);
    }
}
