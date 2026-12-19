package com.mikkytrionze.churchmanagement.contract;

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
 * T139 (019-member-mobile-onboarding, SC-002/SC-003/SC-004, partial): cross-service
 * evidence that every restricted call carries a status check plus a church-scope check.
 *
 * <p>Explicit denial matrix over the V2 decision endpoint
 * ({@code POST /api/v1/members/me/verification/access}):
 *
 * <ul>
 *   <li>Every non-{@code verified} status ({@code pending_verification}, bootstrap
 *       {@code onboarding_incomplete} with no row, {@code rejected}, unknown stored
 *       value) is denied on the in-scope {@code contributions} feature with the exact
 *       contract code {@code 403 STATUS_GATED} and zero state change.</li>
 *   <li>Out-of-scope features ({@code directory_restricted}, {@code
 *       workflows_restricted}) fail closed at validation with the exact contract
 *       code {@code 422 VALIDATION_FAILED} — validation precedes gates, so no
 *       status or cross-church data leaks — with zero state change.</li>
 *   <li>A {@code verified} member calling into another church is denied on the
 *       in-scope {@code contributions} feature with the exact contract code
 *       {@code 403 CROSS_CHURCH_DENIED} and the denial body discloses zero
 *       cross-church member data.</li>
 *   <li>Positive control: a {@code verified} member inside the member church is
 *       granted on the in-scope {@code contributions} feature, proving the gate
 *       is the status plus scope check and not a blanket deny.</li>
 * </ul>
 *
 * <p>New file only (T139 constraint): reuses the T049/T050 fixture and bearer shape,
 * asserts no production change. SC-007 audit-row evidence lives in the sibling
 * {@code MemberSc007AuditEvidenceIT} class.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberSc002EvidenceMatrixTest {

    // Redis-backed revocation checks. The real service fails closed when Redis is
    // undeterminable; this context has no Redis, so stub the checks to stay deterministic.
    @MockitoBean
    private TokenRevocationService tokenRevocationService;

    private static final String ACCESS_URL = "/api/v1/members/me/verification/access";

    private static final List<String> RESTRICTED_FEATURES = List.of("contributions");

    /** Out-of-scope features: rejected at validation (422), never gated. */
    private static final List<String> OUT_OF_SCOPE_FEATURES = List.of(
            "directory_restricted", "workflows_restricted");

    /** Sentinel PII planted on the other-church decoy; must never leak into a denial. */
    private static final String DECOY_TEL = "+234990000111";
    private static final String DECOY_EMAIL = "zebracross.decoy@example.test";
    private static final String DECOY_LAST_NAME = "Zebracrossdecoy";

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;
    @Autowired MemberVerificationStatusRepository verificationStatusRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    private Church churchA;
    private Church churchB;
    private Member pendingMember;
    private Member freshMember;
    private Member rejectedMember;
    private Member verifiedMember;
    private Member unknownMember;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM member_audit_events");
        verificationStatusRepository.deleteAll();
        jdbcTemplate.execute("DELETE FROM member_profiles");
        jdbcTemplate.execute("DELETE FROM member_media_assets");
        memberRepository.deleteAll();
        jdbcTemplate.execute("DELETE FROM user_church_scopes");
        churchRepository.deleteAll();

        churchA = churchRepository.save(Church.builder()
                .name("Evidence Church A").address("1 Evidence Way")
                .status("ACTIVE").churchType("PARENT").build());
        churchB = churchRepository.save(Church.builder()
                .name("Evidence Church B").address("2 Evidence Way")
                .status("ACTIVE").churchType("PARENT").build());

        pendingMember = saveMember(churchA, "+234910000101", "evidence.pending@example.test", 921L);
        seedStatus(pendingMember.getId(), MemberVerificationStatus.PENDING_VERIFICATION);
        freshMember = saveMember(churchA, "+234910000102", "evidence.fresh@example.test", 922L);
        rejectedMember = saveMember(churchA, "+234910000103", "evidence.rejected@example.test", 923L);
        seedStatus(rejectedMember.getId(), MemberVerificationStatus.REJECTED);
        verifiedMember = saveMember(churchA, "+234910000104", "evidence.verified@example.test", 924L);
        seedStatus(verifiedMember.getId(), MemberVerificationStatus.VERIFIED);
        unknownMember = saveMember(churchA, "+234910000105", "evidence.unknown@example.test", 925L);
        seedStatus(unknownMember.getId(), "archived");

        // Other-church decoy carrying sentinel PII for the zero-disclosure pins.
        saveDecoy(churchB);
    }

    // ------------------------------------------------------------------
    // SC-002: 100% of non-verified restricted attempts fail closed
    // ------------------------------------------------------------------

    @Test
    void nonVerifiedMatrix_everyStatusTimesEveryFeatureIsDeniedWith403StatusGated() throws Exception {
        long auditBefore = statusChangeAuditCount();
        Map<Long, String> statusBefore = currentStatuses();

        List<Member> subjects = List.of(pendingMember, freshMember, rejectedMember, unknownMember);
        List<String> expectedCurrent = List.of(
                MemberVerificationStatus.PENDING_VERIFICATION,
                MemberVerificationStatus.ONBOARDING_INCOMPLETE,
                MemberVerificationStatus.REJECTED,
                MemberVerificationStatus.ONBOARDING_INCOMPLETE);

        for (int i = 0; i < subjects.size(); i++) {
            Member subject = subjects.get(i);
            for (String feature : RESTRICTED_FEATURES) {
                mockMvc.perform(post(ACCESS_URL)
                                .header("Authorization", "Bearer " + token(subject))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(accessBody(feature, churchA.getId())))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.status").value(403))
                        .andExpect(jsonPath("$.error").value("STATUS_GATED"))
                        .andExpect(jsonPath("$.message").exists())
                        .andExpect(jsonPath("$.requestId").exists())
                        .andExpect(jsonPath("$.currentStatus").value(expectedCurrent.get(i)))
                        .andExpect(jsonPath("$.requestedStatus").value("verified"));
            }
        }

        assertThat(statusChangeAuditCount())
                .as("denied attempts write zero STATUS_CHANGE audit rows: no state change")
                .isEqualTo(auditBefore);
        assertThat(currentStatuses())
                .as("denied attempts change no verification state")
                .isEqualTo(statusBefore);
    }

    // ------------------------------------------------------------------
    // Out-of-scope features: validation precedes gates (422, fail closed)
    // ------------------------------------------------------------------

    @Test
    void outOfScopeMatrix_everyStatusTimesOutOfScopeFeaturesIsRejectedWith422ValidationFailed()
            throws Exception {
        long auditBefore = statusChangeAuditCount();
        Map<Long, String> statusBefore = currentStatuses();

        List<Member> subjects = List.of(pendingMember, freshMember, rejectedMember,
                unknownMember, verifiedMember);
        for (Member subject : subjects) {
            for (String feature : OUT_OF_SCOPE_FEATURES) {
                String body = mockMvc.perform(post(ACCESS_URL)
                                .header("Authorization", "Bearer " + token(subject))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(accessBody(feature, churchA.getId())))
                        .andExpect(status().isUnprocessableEntity())
                        .andExpect(jsonPath("$.status").value(422))
                        .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                        .andExpect(jsonPath("$.message").exists())
                        .andExpect(jsonPath("$.requestId").exists())
                        .andExpect(jsonPath("$.fields.feature").exists())
                        .andReturn().getResponse().getContentAsString();

                assertThat(body)
                        .as("validation denial discloses zero member data [%s]", feature)
                        .doesNotContain(DECOY_TEL)
                        .doesNotContain(DECOY_EMAIL)
                        .doesNotContain(DECOY_LAST_NAME)
                        .doesNotContain("granted");
            }
        }

        assertThat(statusChangeAuditCount())
                .as("validation rejections write zero STATUS_CHANGE audit rows: no state change")
                .isEqualTo(auditBefore);
        assertThat(currentStatuses())
                .as("validation rejections change no verification state")
                .isEqualTo(statusBefore);
    }

    // ------------------------------------------------------------------
    // SC-003/SC-004: every restricted call carries the church-scope check;
    // zero cross-church disclosure
    // ------------------------------------------------------------------

    @Test
    void crossChurchMatrix_verifiedMemberIntoOtherChurchIsDeniedWithZeroDisclosure() throws Exception {
        long auditBefore = statusChangeAuditCount();

        for (String feature : RESTRICTED_FEATURES) {
            String body = mockMvc.perform(post(ACCESS_URL)
                            .header("Authorization", "Bearer " + token(verifiedMember))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(accessBody(feature, churchB.getId())))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403))
                    .andExpect(jsonPath("$.error").value("CROSS_CHURCH_DENIED"))
                    .andExpect(jsonPath("$.message").exists())
                    .andExpect(jsonPath("$.requestId").exists())
                    .andReturn().getResponse().getContentAsString();

            assertThat(body)
                    .as("cross-church denial discloses zero other-church member data [%s]", feature)
                    .doesNotContain(DECOY_TEL)
                    .doesNotContain(DECOY_EMAIL)
                    .doesNotContain(DECOY_LAST_NAME)
                    .doesNotContain("granted");
        }

        assertThat(statusChangeAuditCount())
                .as("cross-church denials write zero STATUS_CHANGE audit rows: no state change")
                .isEqualTo(auditBefore);
        assertThat(currentStatusOf(verifiedMember.getId()))
                .as("cross-church denial changes no verification state")
                .isEqualTo(MemberVerificationStatus.VERIFIED);
    }

    // ------------------------------------------------------------------
    // Positive control: the gate is status plus scope, not a blanket deny
    // ------------------------------------------------------------------

    @Test
    void verifiedOwnChurch_isGrantedOnEveryRestrictedFeature() throws Exception {
        for (String feature : RESTRICTED_FEATURES) {
            mockMvc.perform(post(ACCESS_URL)
                            .header("Authorization", "Bearer " + token(verifiedMember))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(accessBody(feature, churchA.getId())))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.granted").value(true))
                    .andExpect(jsonPath("$.feature").value(feature))
                    .andExpect(jsonPath("$.churchId").value(churchA.getId().intValue()))
                    .andExpect(jsonPath("$.status").value("verified"));
        }
    }

    @Test
    void unauthenticated_isDeniedWith401Unauthenticated() throws Exception {
        mockMvc.perform(post(ACCESS_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", 1L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.requestId").exists());
    }

    // ------------------------------------------------------------------
    // Helpers (T049/T050 fixture shape; no production impact)
    // ------------------------------------------------------------------

    private Member saveMember(Church church, String tel, String email, long userId) {
        return memberRepository.save(Member.builder()
                .tel(tel).firstName("Evidence").lastName("Member" + userId).middleName("T")
                .emailAddress(email).gender(Gender.FEMALE)
                .church(church).userId(userId).build());
    }

    private void saveDecoy(Church church) {
        memberRepository.save(Member.builder()
                .tel(DECOY_TEL).firstName("Decoy").lastName(DECOY_LAST_NAME).middleName("D")
                .emailAddress(DECOY_EMAIL).gender(Gender.MALE)
                .church(church).userId(926L).build());
    }

    private void seedStatus(Long memberId, String statusValue) {
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(memberId)
                .status(statusValue)
                .effectiveAt(LocalDateTime.now()).actorId(10L).build());
    }

    private String accessBody(String feature, long churchId) {
        return "{\"feature\":\"" + feature + "\",\"churchId\":" + churchId + "}";
    }

    private long statusChangeAuditCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events WHERE event_type = 'STATUS_CHANGE'",
                Long.class);
        return count == null ? 0 : count;
    }

    private String currentStatusOf(Long memberId) {
        List<String> rows = jdbcTemplate.queryForList(
                "SELECT status FROM member_verification_status WHERE member_id = ?",
                String.class, memberId);
        return rows.isEmpty() ? MemberVerificationStatus.ONBOARDING_INCOMPLETE : rows.get(0);
    }

    private Map<Long, String> currentStatuses() {
        Map<Long, String> snapshot = new HashMap<>();
        for (Member member : List.of(pendingMember, freshMember, rejectedMember,
                verifiedMember, unknownMember)) {
            snapshot.put(member.getId(), currentStatusOf(member.getId()));
        }
        return snapshot;
    }

    private String token(Member target) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", target.getUserId());
        claims.put("churchId", target.getChurch().getId());
        claims.put("perm_epoch", 0L);
        claims.put("jti", "jti-" + UUID.randomUUID());
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", List.of("PROFILE:READ", "PROFILE:UPDATE"));
        return jwtUtil.generateToken(target.getTel(), 3_600_000L, "access", claims);
    }
}
