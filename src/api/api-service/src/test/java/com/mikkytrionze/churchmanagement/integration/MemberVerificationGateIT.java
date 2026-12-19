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
 * T050 [US3] Fail-first negative security tests for FR-022, FR-316, FR-317.
 *
 * <p>Covers cross-church denial on the restricted-access surface, invalid-transition
 * rejection (approving an already {@code verified} member is rejected with the current
 * status unchanged and zero side effects), and global identity uniqueness (a phone/email
 * already used in another church is rejected with 409 naming the conflicting field and
 * message "already exists").
 *
 * <p>Expected state: every test FAILS until T052–T054 implement
 * {@code MemberVerificationService}, {@code MemberRestrictedController}, and
 * {@code MemberVerificationController} with the verification-contract (v1.0.0)
 * error envelope ({@code status}/{@code error}/{@code message}/{@code requestId},
 * plus {@code currentStatus}/{@code requestedStatus} on transition errors and
 * {@code conflictingField} on conflict errors).
 *
 * <p>Routes under test match the T049 contract pins plus the profile contract:
 * <ul>
 *   <li>{@code POST /api/v1/members/me/verification/access} (V2) with
 *       {@code {"feature","churchId"}} — cross-church use denied.</li>
 *   <li>{@code POST /api/v1/members/verification/approve} (V3) — a repeat on an
 *       already {@code verified} member must return {@code 422 INVALID_TRANSITION},
 *       not a second approval (mirrors the T049 {@code approve_repeatWithoutKeyOnVerified}
 *       pin, with zero-side-effect assertions).</li>
 *   <li>{@code POST /api/v1/members/me/profile/submit} (P4) — cross-church duplicates
 *       must return {@code 409 PHONE_CONFLICT}/{@code 409 EMAIL_CONFLICT}.</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberVerificationGateIT {

    // Redis-backed revocation checks. The real service fails closed when Redis is
    // undeterminable; this context has no Redis, so stub the checks to stay deterministic.
    @MockitoBean
    private TokenRevocationService tokenRevocationService;

    private static final String ACCESS_URL = "/api/v1/members/me/verification/access";
    private static final String APPROVE_URL = "/api/v1/members/verification/approve";
    private static final String SUBMIT_URL = "/api/v1/members/me/profile/submit";

    private static final String OTHER_CHURCH_PHONE = "+2348031111000";
    private static final String OTHER_CHURCH_EMAIL = "taken.in.a@example.test";

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;
    @Autowired MemberVerificationStatusRepository verificationStatusRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    private Church churchA;
    private Church churchB;
    private Member memberA;
    private Member memberB;

    @BeforeEach
    void setUp() {
        verificationStatusRepository.deleteAll();
        jdbcTemplate.execute("DELETE FROM member_audit_events");
        // Order matters: profiles and assets reference members, so they go first.
        // The shared test context reuses one schema across classes, and other
        // member suites leave staged assets behind — without these two lines a
        // leftover asset blocks member cleanup with an FK violation.
        jdbcTemplate.execute("DELETE FROM member_profiles");
        jdbcTemplate.execute("DELETE FROM member_media_assets");
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        churchA = churchRepository.save(Church.builder()
                .name("Gate Church A").address("1 Gate Way").status("ACTIVE").churchType("PARENT")
                .build());
        churchB = churchRepository.save(Church.builder()
                .name("Gate Church B").address("2 Gate Way").status("ACTIVE").churchType("PARENT")
                .build());
        memberA = memberRepository.save(Member.builder()
                .tel(OTHER_CHURCH_PHONE).firstName("Gate").lastName("Alpha").middleName("A")
                .emailAddress(OTHER_CHURCH_EMAIL).gender(Gender.FEMALE)
                .church(churchA).userId(710L).build());
        memberB = memberRepository.save(Member.builder()
                .tel("+2348032222000").firstName("Gate").lastName("Beta").middleName("B")
                .emailAddress("gate.beta@example.test").gender(Gender.MALE)
                .church(churchB).userId(720L).build());
        // memberA carries a verified row so the restricted-access denials exercise the
        // cross-church branch (which precedes the status gate) with a fully seeded
        // principal. memberB stays row-free (onboarding_incomplete) so the P4 conflict
        // pins reach global-uniqueness instead of the locked-while-pending denial.
        seedVerificationStatus(memberA.getId(), MemberVerificationStatus.VERIFIED);
    }

    // ------------------------------------------------------------------
    // FR-022 — cross-church denial on the restricted-access surface
    // ------------------------------------------------------------------

    @Test
    void crossChurchContributionsAccess_isDeniedWith403CrossChurchDeniedAndNoDisclosure() throws Exception {
        String body = mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", "Bearer " + token(memberA, churchA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", churchB.getId())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("CROSS_CHURCH_DENIED"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.requestId").exists())
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .as("denial discloses zero cross-church member data")
                .doesNotContain("Beta")
                .doesNotContain("+2348032222000")
                .doesNotContain("gate.beta@example.test");
    }

    @Test
    void outOfScopeRestrictedDirectoryAccess_isRejectedWith422ValidationFailed() throws Exception {
        // Directory/workflow surfaces live outside user scope (020 tiers):
        // validation precedes gates, so the request fails closed with 422
        // VALIDATION_FAILED even cross-church — never granted, no disclosure.
        for (String feature : List.of("directory_restricted", "workflows_restricted")) {
            String body = mockMvc.perform(post(ACCESS_URL)
                            .header("Authorization", "Bearer " + token(memberA, churchA))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(accessBody(feature, churchB.getId())))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.status").value(422))
                    .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.message").exists())
                    .andExpect(jsonPath("$.requestId").exists())
                    .andExpect(jsonPath("$.fields.feature").exists())
                    .andReturn().getResponse().getContentAsString();

            assertThat(body)
                    .as("validation denial discloses zero cross-church member data [%s]", feature)
                    .doesNotContain("Beta")
                    .doesNotContain("+2348032222000")
                    .doesNotContain("gate.beta@example.test");
        }
    }

    // ------------------------------------------------------------------
    // FR-316/FR-317 — invalid-transition rejection with zero side effects
    // ------------------------------------------------------------------

    @Test
    void approveOnAlreadyVerifiedMember_isRejectedWith422InvalidTransitionAndStatusUnchanged() throws Exception {
        seedVerificationStatus(memberA.getId(), "verified");
        long auditBefore = auditCountFor(memberA.getId());

        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", "Bearer " + adminToken(churchA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"memberId":%d,"churchId":%d,"idempotencyKey":"gate-approve-%s"}
                                """.formatted(memberA.getId(), churchA.getId(), UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"))
                .andExpect(jsonPath("$.currentStatus").value("verified"))
                .andExpect(jsonPath("$.requestedStatus").exists())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.requestId").exists());

        assertThat(currentStatusOf(memberA.getId()))
                .as("invalid verified-to-pending_verification move keeps the current status")
                .isEqualTo("verified");
        assertThat(auditCountFor(memberA.getId()))
                .as("rejected transition records zero side effects")
                .isEqualTo(auditBefore);
    }

    // ------------------------------------------------------------------
    // Global uniqueness — duplicate phone/email from another church
    // ------------------------------------------------------------------

    @Test
    void submitWithPhoneFromAnotherChurch_isRejectedWith409NamingPhone() throws Exception {
        long auditBefore = auditCountFor(memberB.getId());

        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(memberB, churchB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody(OTHER_CHURCH_PHONE, "unique.beta@example.test",
                                "submit-gate-phone-" + UUID.randomUUID())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("PHONE_CONFLICT"))
                .andExpect(jsonPath("$.conflictingField").value("phone"))
                .andExpect(jsonPath("$.message", org.hamcrest.Matchers.containsString("already exists")))
                .andExpect(jsonPath("$.requestId").exists());

        assertThat(profileCountFor(memberB.getId()))
                .as("conflict creates no profile row: zero side effects")
                .isZero();
        assertThat(auditCountFor(memberB.getId()))
                .as("conflict records no status-change side effects")
                .isEqualTo(auditBefore);
    }

    @Test
    void submitWithEmailFromAnotherChurch_isRejectedWith409NamingEmail() throws Exception {
        long auditBefore = auditCountFor(memberB.getId());

        // Canonical duplicate: surrounding spaces plus different case must still conflict.
        String canonicalDuplicate = "  TAKEN.IN.A@EXAMPLE.TEST  ";
        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(memberB, churchB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody("+2348033333000", canonicalDuplicate,
                                "submit-gate-email-" + UUID.randomUUID())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("EMAIL_CONFLICT"))
                .andExpect(jsonPath("$.conflictingField").value("email"))
                .andExpect(jsonPath("$.message", org.hamcrest.Matchers.containsString("already exists")))
                .andExpect(jsonPath("$.requestId").exists());

        assertThat(profileCountFor(memberB.getId()))
                .as("conflict creates no profile row: zero side effects")
                .isZero();
        assertThat(auditCountFor(memberB.getId()))
                .as("conflict records no status-change side effects")
                .isEqualTo(auditBefore);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private String accessBody(String feature, long churchId) {
        return "{\"feature\":\"" + feature + "\",\"churchId\":" + churchId + "}";
    }

    private String submitBody(String phone, String email, String idempotencyKey) {
        return """
                {"displayName":"Gate Beta","phone":"%s",
                 "email":"%s","street":"2 Gate Way",
                 "city":"Lagos","state":"Lagos","country":"Nigeria","postalCode":"100001",
                 "baptismStatus":"baptized","baptismDate":"2020-05-01","baptismPlace":"Gate Church",
                 "communicantStatus":"communicant","communicantDate":"2021-06-01",
                 "communicantPlace":"Gate Church","photoId":1,"idempotencyKey":"%s"}
                """.formatted(phone, email, idempotencyKey);
    }

    private void seedVerificationStatus(long memberId, String statusValue) {
        MemberVerificationStatus row = verificationStatusRepository.findById(memberId)
                .orElseGet(() -> MemberVerificationStatus.builder()
                        .memberId(memberId).build());
        row.setStatus(statusValue);
        row.setEffectiveAt(LocalDateTime.now());
        verificationStatusRepository.saveAndFlush(row);
    }

    private String currentStatusOf(long memberId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM member_verification_status WHERE member_id = ?", String.class, memberId);
    }

    private long profileCountFor(long memberId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_profiles WHERE member_id = ?", Long.class, memberId);
        return count == null ? 0 : count;
    }

    private long auditCountFor(long memberId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events WHERE subject_member_id = ?", Long.class, memberId);
        return count == null ? 0 : count;
    }

    private String token(Member target, Church home) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", target.getUserId());
        claims.put("churchId", home.getId());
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

    private String adminToken(Church scope) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", 900L);
        claims.put("churchId", scope.getId());
        claims.put("perm_epoch", 0L);
        claims.put("jti", "jti-" + UUID.randomUUID());
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", List.of("ROLE_ADMIN", "MEMBERS:READ", "MEMBERS:UPDATE"));
        return jwtUtil.generateToken("gate.admin", 3_600_000L, "access", claims);
    }
}
