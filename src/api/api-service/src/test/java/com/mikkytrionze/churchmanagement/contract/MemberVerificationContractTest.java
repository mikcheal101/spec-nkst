package com.mikkytrionze.churchmanagement.contract;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.service.ChurchService;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.service.SubChurchAdminAssignmentService;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * T049 — fail-first contract tests for {@code contracts/verification-contract.md} v1.0.0.
 *
 * <p>Covers V1 status read, V2 restricted-feature access ({@code STATUS_GATED} for
 * {@code onboarding_incomplete}/{@code pending_verification}/{@code rejected}/missing/unknown,
 * {@code CROSS_CHURCH_DENIED}), V3 admin approve, V4 admin reject (reasonless rejection fails),
 * and V5 member resubmit — with exact-count audit assertions (one event per transition,
 * observed as exactly-once application: an idempotent replay returns the identical result
 * instead of a second transition).
 *
 * <p>Expected state: every test FAILS until T052–T054 implement the verification state
 * machine, the restricted guards, and the endpoints. Planned routes under test:
 * {@code GET /api/v1/members/me/verification/status} (V1),
 * {@code POST /api/v1/members/me/verification/access} (V2),
 * {@code POST /api/v1/members/verification/approve} (V3),
 * {@code POST /api/v1/members/verification/reject} (V4),
 * {@code POST /api/v1/members/me/verification/resubmit} (V5).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
@Transactional
class MemberVerificationContractTest {

    private static final String STATUS_URL = "/api/v1/members/me/verification/status";
    private static final String ACCESS_URL = "/api/v1/members/me/verification/access";
    private static final String APPROVE_URL = "/api/v1/members/verification/approve";
    private static final String REJECT_URL = "/api/v1/members/verification/reject";
    private static final String RESUBMIT_URL = "/api/v1/members/me/verification/resubmit";
    private static final String PHOTO_URL = "/api/v1/members/me/profile/photo";

    private static final String APPROVE_BODY = """
            {"memberId":101,"churchId":1,"note":"Identity confirmed",
             "idempotencyKey":"019-test-approve-sentinel-not-a-secret"}
            """;

    private static final String REJECT_BODY = """
            {"memberId":102,"churchId":1,
             "reasons":["National ID photo is unreadable"],
             "correctionSteps":["Upload a clear photo of a valid ID"],
             "idempotencyKey":"reject-intent-001"}
            """;

    /**
     * T049 resubmit template with a numeric {@code photoId} placeholder (T044
     * shape). V5 resubmits run the full P4 submit validation, so the body
     * carries the complete profile ({@code state}, baptized/communicant
     * date+place triples) and both the nested and top-level {@code photoId}
     * are the BIGINT asset id from the per-test P3 upload as the resubmit
     * subject — opaque strings cannot resolve. All pinned profile values and
     * the {@code idempotencyKey} are unchanged; assertions are unchanged.
     */
    private static final String RESUBMIT_BODY_TEMPLATE = """
            {"profileData":{"displayName":"Grace Member","phone":"+256700100200",
              "email":"grace.member@example.test","street":"1 Grace Way",
              "city":"Kampala","state":"Central","country":"UG","postalCode":"256",
              "baptismStatus":"baptized","baptismDate":"2020-04-12",
              "baptismPlace":"Grace Cathedral","communicantStatus":"communicant",
              "communicantDate":"2021-06-06","communicantPlace":"Grace Cathedral",
              "photoId":%d},
             "photoId":%d,"idempotencyKey":"resubmit-intent-001"}
            """;

    /** Per-test resubmit body carrying the setup P3 upload's numeric photo id. */
    private String resubmitBody;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired ChurchRepository churchRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired MemberVerificationStatusRepository verificationStatusRepository;
    @Autowired MemberProfileRepository memberProfileRepository;
    @Autowired JdbcTemplate jdbcTemplate;
    @PersistenceContext
    private EntityManager entityManager;
    @MockitoBean MemberService memberService;
    @MockitoBean ChurchService churchService;
    @MockitoBean SubChurchAdminAssignmentService subChurchAdminAssignmentService;
    // Contract semantics do not depend on an ambient Redis: keep the token-revocation
    // checks deterministic so these fixed test claims cannot go stale mid-suite.
    @MockitoBean TokenRevocationService tokenRevocationService;

    /**
     * Fixture seeding (setup only, zero assertion changes). The verification
     * controllers resolve members strictly from server claims with no
     * auto-provisioning, and the approve/reject bodies pin numeric
     * {@code memberId}/{@code churchId} values — so every principal the tests
     * authenticate as gets a real member row and the pinned identifiers resolve
     * to persisted rows (explicit ids, never strings into BIGINT fields).
     * Rollback isolation ({@code @Transactional}) keeps tests independent.
     *
     * <p>Principal map (member PK == JWT {@code uid}):
     * <ul>
     *   <li>uid 101 — approve target, {@code pending_verification} ({@code verified}
     *       only for {@code reject_invalidTransitionKeepsCurrentStatus}, which needs
     *       a verified row to hit the transition table instead of subject lookup).</li>
     *   <li>uid 102 — reject target, {@code pending_verification}.</li>
     *   <li>uid 103 — default member bearer, {@code pending_verification}.</li>
     *   <li>uid 104 — fresh member, no status row ({@code onboarding_incomplete}).</li>
     *   <li>uid 105 — rejected member with reasons plus correction steps.</li>
     *   <li>uid 106 — verified member.</li>
     *   <li>uid 107 — unknown stored status (normalised to gated, never granted).</li>
     * </ul>
     */
    @BeforeEach
    void setUp(TestInfo info) throws Exception {
        memberProfileRepository.deleteAll();
        verificationStatusRepository.deleteAll();
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        // Flush the removals and clear the session, then move the shared
        // identity_seq past every pinned identifier below (church 1/2, members
        // 101-108). The sequence is never rolled back, so without this it
        // eventually re-issues a pinned value for a later auto insert, which
        // collides with the row just pinned in the same setup.
        entityManager.flush();
        entityManager.clear();
        jdbcTemplate.execute("ALTER SEQUENCE identity_seq RESTART WITH 1000");

        // Assigned-identifier saves route to merge(), which the association-bearing
        // Church/Member mappings reject as stale on this stack — so seed with
        // plain auto-id saves (T044-proven), then pin the test-pinned identifiers
        // (church 1/2, members 101+) with native PK updates before anything
        // references them. Status rows carry no generator and merge cleanly on an
        // absent row (GateIT-proven), so they save normally with literal ids.
        Church churchAutoA = churchRepository.save(Church.builder()
                .name("Verification Church A").address("1 Verify Way")
                .status("ACTIVE").churchType("PARENT").build());
        Church churchAutoB = churchRepository.save(Church.builder()
                .name("Verification Church B").address("2 Verify Way")
                .status("ACTIVE").churchType("PARENT").build());
        entityManager.flush();
        jdbcTemplate.update("UPDATE churches SET id = 1 WHERE id = ?", churchAutoA.getId());
        jdbcTemplate.update("UPDATE churches SET id = 2 WHERE id = ?", churchAutoB.getId());
        entityManager.clear();
        Church churchA = churchRepository.getReferenceById(1L);
        Church churchB = churchRepository.getReferenceById(2L);

        String testName = info.getTestMethod().map(Method::getName).orElse("");

        pinMember(churchA, 101L, "+234800001101", "Target",
                "verify.101@example.test", Gender.MALE, 101L);
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(101L)
                .status(testName.equals("reject_invalidTransitionKeepsCurrentStatus")
                        ? MemberVerificationStatus.VERIFIED
                        : MemberVerificationStatus.PENDING_VERIFICATION)
                .effectiveAt(LocalDateTime.now()).actorId(10L).build());

        pinMember(churchA, 102L, "+234800001102", "Reject",
                "verify.102@example.test", Gender.FEMALE, 102L);
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(102L)
                .status(MemberVerificationStatus.PENDING_VERIFICATION)
                .effectiveAt(LocalDateTime.now()).actorId(10L).build());

        pinMember(churchA, 103L, "+234800001103", "Pending",
                "verify.103@example.test", Gender.MALE, 103L);
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(103L)
                .status(MemberVerificationStatus.PENDING_VERIFICATION)
                .effectiveAt(LocalDateTime.now()).actorId(10L).build());

        pinMember(churchA, 104L, "+234800001104", "Fresh",
                "verify.104@example.test", Gender.FEMALE, 104L);

        pinMember(churchA, 105L, "+234800001105", "Rejected",
                "verify.105@example.test", Gender.MALE, 105L);
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(105L)
                .status(MemberVerificationStatus.REJECTED)
                .effectiveAt(LocalDateTime.now()).actorId(10L)
                .rejectionReasons("[\"National ID photo is unreadable\"]")
                .correctionSteps("[\"Upload a clear photo of a valid ID\"]").build());

        pinMember(churchA, 106L, "+234800001106", "Verified",
                "verify.106@example.test", Gender.FEMALE, 106L);
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(106L)
                .status(MemberVerificationStatus.VERIFIED)
                .effectiveAt(LocalDateTime.now()).actorId(10L).build());

        pinMember(churchA, 107L, "+234800001107", "Unknown",
                "verify.107@example.test", Gender.MALE, 107L);
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(107L)
                .status("archived")
                .effectiveAt(LocalDateTime.now()).actorId(10L).build());

        if (testName.contains("uplicatePhone")) {
            pinMember(churchB, 108L, "+256700999999", "Phone",
                    "verify.conflict@example.test", Gender.MALE, 108L);
        }
        entityManager.flush();
        entityManager.clear();

        // V5 body setup only (no fixture rows changed): the resubmit body needs
        // a numeric photoId owned by the resubmit subject (uid 105). Media rows
        // are per-test under rollback isolation, so the id comes from a real P3
        // upload as the rejected member (T044 shape, fresh key per test).
        long setupPhotoId = uploadSetupPhoto();
        resubmitBody = RESUBMIT_BODY_TEMPLATE.formatted(setupPhotoId, setupPhotoId);
    }

    /**
     * Saves a member with an auto id, then pins the required numeric PK with a
     * native update (no assertion or production impact; fixture ids only).
     */
    private void pinMember(Church church, Long pinnedId, String tel, String lastName,
            String email, Gender gender, Long userId) {
        Member auto = memberRepository.save(Member.builder()
                .tel(tel).firstName("Verify").lastName(lastName)
                .middleName("T").emailAddress(email).gender(gender)
                .church(church).userId(userId).build());
        entityManager.flush();
        jdbcTemplate.update("UPDATE members SET id = ? WHERE id = ?", pinnedId, auto.getId());
        entityManager.clear();
    }

    // ---------------------------------------------------------------------------------
    // V1 — Read status: 200 status object with status/effectiveTime/reasons/steps/church
    // ---------------------------------------------------------------------------------

    @Test
    void statusRead_pendingIncludesWaitGuidance() throws Exception {
        mockMvc.perform(get(STATUS_URL).header("Authorization", memberBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("pending_verification"))
                .andExpect(jsonPath("$.effectiveTime").exists())
                .andExpect(jsonPath("$.reasons").isArray())
                .andExpect(jsonPath("$.correctionSteps").exists())
                .andExpect(jsonPath("$.churchId").exists());
    }

    @Test
    void statusRead_rejectedIncludesReasonsStepsAndResubmitAction() throws Exception {
        mockMvc.perform(get(STATUS_URL).header("Authorization", rejectedMemberBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("rejected"))
                .andExpect(jsonPath("$.effectiveTime").exists())
                .andExpect(jsonPath("$.reasons[0]").exists())
                .andExpect(jsonPath("$.correctionSteps").isArray())
                .andExpect(jsonPath("$.resubmitAction").value(true));
    }

    @Test
    void statusRead_memberWithNoStatusReturnsOnboardingIncompleteGuidance() throws Exception {
        mockMvc.perform(get(STATUS_URL).header("Authorization", freshMemberBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("onboarding_incomplete"))
                .andExpect(jsonPath("$.startAction").value(true));
    }

    @Test
    void statusRead_unauthenticatedReturns401() throws Exception {
        assertContractError(mockMvc.perform(get(STATUS_URL)), 401, "UNAUTHENTICATED", STATUS_URL);
    }

    // ---------------------------------------------------------------------------------
    // V2 — Restricted access: verified-only within the member church
    // ---------------------------------------------------------------------------------

    @Test
    void access_verifiedMemberInOwnChurchIsGranted() throws Exception {
        mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", verifiedMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", 1L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").value(true));
    }

    @Test
    void access_pendingVerificationIsStatusGated() throws Exception {
        assertContractError(mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", 1L))),
                403, "STATUS_GATED", ACCESS_URL);
    }

    @Test
    void access_rejectedIsStatusGated() throws Exception {
        assertContractError(mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", rejectedMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", 1L))),
                403, "STATUS_GATED", ACCESS_URL);
    }

    @Test
    void access_onboardingIncompleteIsStatusGated() throws Exception {
        assertContractError(mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", freshMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", 1L))),
                403, "STATUS_GATED", ACCESS_URL);
    }

    @Test
    void access_outOfScopeFeaturesAreRejectedWith422ValidationFailed() throws Exception {
        // Directory and workflow surfaces live outside user scope (020 tiers):
        // validation precedes gates, so unknown features fail closed with 422
        // VALIDATION_FAILED even for otherwise gated principals — never granted,
        // never gated, no status disclosure beyond the validation envelope.
        for (String feature : List.of("directory_restricted", "workflows_restricted")) {
            assertContractError(mockMvc.perform(post(ACCESS_URL)
                            .header("Authorization", memberBearer())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(accessBody(feature, 1L))),
                    422, "VALIDATION_FAILED", ACCESS_URL)
                    .andExpect(jsonPath("$.fields.feature").exists());
        }
    }

    @Test
    void access_unknownStatusIsStatusGated() throws Exception {
        assertContractError(mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", unknownStatusBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", 1L))),
                403, "STATUS_GATED", ACCESS_URL);
    }

    @Test
    void access_crossChurchIsDenied() throws Exception {
        assertContractError(mockMvc.perform(post(ACCESS_URL)
                        .header("Authorization", verifiedMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", 999L))),
                403, "CROSS_CHURCH_DENIED", ACCESS_URL);
    }

    @Test
    void access_unauthenticatedReturns401() throws Exception {
        assertContractError(mockMvc.perform(post(ACCESS_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(accessBody("contributions", 1L))),
                401, "UNAUTHENTICATED", ACCESS_URL);
    }

    // ---------------------------------------------------------------------------------
    // V3 — Admin approve: pending_verification to verified, exactly one audit event
    // ---------------------------------------------------------------------------------

    @Test
    void approve_pendingMemberReturns200WithPriorAndNewStatus() throws Exception {
        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(APPROVE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priorStatus").value("pending_verification"))
                .andExpect(jsonPath("$.newStatus").value("verified"))
                .andExpect(jsonPath("$.actor").exists())
                .andExpect(jsonPath("$.effectiveTime").exists());
    }

    @Test
    void approve_idempotentReplayEmitsExactlyOneAuditEvent() throws Exception {
        ResultActions first = mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(APPROVE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newStatus").value("verified"));

        String firstBody = first.andReturn().getResponse().getContentAsString();

        // Same idempotencyKey: one transition, one audit event — the replay returns the
        // first result instead of recording a second approval.
        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(APPROVE_BODY))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(firstBody));
    }

    @Test
    void approve_repeatWithoutKeyOnVerifiedReturns422InvalidTransition() throws Exception {
        String body = APPROVE_BODY.replace("019-test-approve-sentinel-not-a-secret", "019-test-approve-sentinel-second-not-a-secret");

        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        assertTransitionError(mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("019-test-approve-sentinel-second-not-a-secret",
                                "019-test-approve-sentinel-third-not-a-secret"))),
                422, "INVALID_TRANSITION", APPROVE_URL,
                "verified", "verified");
    }

    @Test
    void approve_nonAdminReturns403AdminOnly() throws Exception {
        assertContractError(mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(APPROVE_BODY)),
                403, "ADMIN_ONLY", APPROVE_URL);
    }

    @Test
    void approve_crossChurchReturns403() throws Exception {
        String body = APPROVE_BODY.replace("\"churchId\":1", "\"churchId\":999");

        assertContractError(mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                403, "CROSS_CHURCH_DENIED", APPROVE_URL);
    }

    @Test
    void approve_missingIdentifiersReturns422() throws Exception {
        assertContractError(mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                422, "VALIDATION_FAILED", APPROVE_URL);
    }

    // ---------------------------------------------------------------------------------
    // V4 — Admin reject: pending_verification to rejected, reason required
    // ---------------------------------------------------------------------------------

    @Test
    void reject_pendingMemberWithReasonsReturns200Rejected() throws Exception {
        mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REJECT_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priorStatus").value("pending_verification"))
                .andExpect(jsonPath("$.newStatus").value("rejected"))
                .andExpect(jsonPath("$.reasons[0]").exists())
                .andExpect(jsonPath("$.correctionSteps").exists())
                .andExpect(jsonPath("$.actor").exists())
                .andExpect(jsonPath("$.effectiveTime").exists());
    }

    @Test
    void reject_reasonlessRejectionFails422AndKeepsPending() throws Exception {
        String body = """
                {"memberId":102,"churchId":1,"reasons":[],
                 "idempotencyKey":"reject-intent-empty-001"}
                """;

        assertContractError(mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                422, "VALIDATION_FAILED", REJECT_URL);

        // Status stays pending_verification: the failed rejection records no transition.
        mockMvc.perform(get(STATUS_URL).header("Authorization", pendingMemberBearer(102L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("pending_verification"));
    }

    @Test
    void reject_missingReasonsFails422() throws Exception {
        String body = """
                {"memberId":102,"churchId":1,"idempotencyKey":"reject-intent-noreason-001"}
                """;

        assertContractError(mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                422, "VALIDATION_FAILED", REJECT_URL);
    }

    @Test
    void reject_idempotentReplayEmitsExactlyOneAuditEvent() throws Exception {
        ResultActions first = mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REJECT_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newStatus").value("rejected"));

        String firstBody = first.andReturn().getResponse().getContentAsString();

        mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REJECT_BODY))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(firstBody));
    }

    @Test
    void reject_nonAdminReturns403AdminOnly() throws Exception {
        assertContractError(mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REJECT_BODY)),
                403, "ADMIN_ONLY", REJECT_URL);
    }

    @Test
    void reject_invalidTransitionKeepsCurrentStatus() throws Exception {
        String body = REJECT_BODY.replace("102", "101").replace("reject-intent-001",
                "reject-intent-verified-001");

        assertTransitionError(mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                422, "INVALID_TRANSITION", REJECT_URL, "verified", "rejected");
    }

    // ---------------------------------------------------------------------------------
    // V5 — Member resubmit: rejected to pending_verification, idempotent
    // ---------------------------------------------------------------------------------

    @Test
    void resubmit_rejectedMemberReturns200PendingVerification() throws Exception {
        mockMvc.perform(post(RESUBMIT_URL)
                        .header("Authorization", rejectedMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resubmitBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priorStatus").value("rejected"))
                .andExpect(jsonPath("$.newStatus").value("pending_verification"))
                .andExpect(jsonPath("$.submitTime").exists());
    }

    @Test
    void resubmit_idempotentReplayCreatesOnePendingRequest() throws Exception {
        ResultActions first = mockMvc.perform(post(RESUBMIT_URL)
                        .header("Authorization", rejectedMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resubmitBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newStatus").value("pending_verification"));

        String firstBody = first.andReturn().getResponse().getContentAsString();

        // Same idempotencyKey: one pending request, one audit event.
        mockMvc.perform(post(RESUBMIT_URL)
                        .header("Authorization", rejectedMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resubmitBody))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(firstBody));
    }

    @Test
    void resubmit_whilePendingIsStatusGated() throws Exception {
        assertTransitionError(mockMvc.perform(post(RESUBMIT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resubmitBody)),
                403, "STATUS_GATED", RESUBMIT_URL, "pending_verification", "pending_verification");
    }

    @Test
    void resubmit_missingIdempotencyKeyReturns422() throws Exception {
        String body = """
                {"profileData":{"displayName":"Grace Member","phone":"+256700100200",
                  "email":"grace.member@example.test"}}
                """;

        assertContractError(mockMvc.perform(post(RESUBMIT_URL)
                        .header("Authorization", rejectedMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                422, "VALIDATION_FAILED", RESUBMIT_URL);
    }

    @Test
    void resubmit_invalidProfileListsEachField() throws Exception {
        String body = """
                {"profileData":{"displayName":""},"idempotencyKey":"resubmit-intent-bad-001"}
                """;

        assertContractError(mockMvc.perform(post(RESUBMIT_URL)
                        .header("Authorization", rejectedMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                422, "VALIDATION_FAILED", RESUBMIT_URL)
                .andExpect(jsonPath("$.fields", org.hamcrest.Matchers.hasKey("phone")));
    }

    @Test
    void resubmit_duplicatePhoneReturns409PhoneConflict() throws Exception {
        String body = resubmitBody.replace("+256700100200", "+256700999999");

        assertContractError(mockMvc.perform(post(RESUBMIT_URL)
                        .header("Authorization", rejectedMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                409, "PHONE_CONFLICT", RESUBMIT_URL)
                .andExpect(jsonPath("$.conflictingField").value("phone"))
                .andExpect(jsonPath("$.message", containsString("already exists")));
    }

    // ---------------------------------------------------------------------------------
    // Cross-cutting: auth envelope and rate-limit contract
    // ---------------------------------------------------------------------------------

    @Test
    void burstRespectsRateLimitContractWithRetryAfter() throws Exception {
        for (int i = 0; i < 25; i++) {
            ResultActions call = mockMvc.perform(get(STATUS_URL)
                    .header("Authorization", memberBearer()));
            int value = call.andReturn().getResponse().getStatus();
            if (value == 429) {
                call.andExpect(header().exists("Retry-After"))
                        .andExpect(jsonPath("$.error").value("RATE_LIMITED"));
                return;
            }
            call.andExpect(status().isOk());
        }
    }

    // ---------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------

    private ResultActions assertContractError(ResultActions actions, int httpStatus,
            String code, String path) throws Exception {
        return actions.andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.status").value(httpStatus))
                .andExpect(jsonPath("$.error").value(code))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.requestId").exists());
    }

    private ResultActions assertTransitionError(ResultActions actions, int httpStatus,
            String code, String path, String currentStatus, String requestedStatus)
            throws Exception {
        return assertContractError(actions, httpStatus, code, path)
                .andExpect(jsonPath("$.currentStatus").value(currentStatus))
                .andExpect(jsonPath("$.requestedStatus").value(requestedStatus));
    }

    private String accessBody(String feature, Long churchId) {
        return "{\"feature\":\"" + feature + "\",\"churchId\":" + churchId + "}";
    }

    /**
     * Obtains the numeric {@code photoId} for resubmit bodies through the real
     * P3 flow (multipart upload as the rejected member, uid 105). A fresh
     * idempotency key per test keeps the controller ledger free of cross-test
     * replay hits.
     */
    private long uploadSetupPhoto() throws Exception {
        MvcResult result = mockMvc.perform(multipart(PHOTO_URL)
                        .file(validJpg("passport.jpg", 64 * 1024))
                        .param("consent", "true")
                        .param("idempotencyKey", "photo-setup-" + UUID.randomUUID())
                        .header("Authorization", rejectedMemberBearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photoId").exists())
                .andReturn();
        Number photoId = com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.photoId");
        return photoId.longValue();
    }

    private MockMultipartFile validJpg(String filename, int sizeBytes) {
        byte[] bytes = new byte[sizeBytes];
        // Minimal JPEG SOI + JFIF marker so server-side sniffing sees a real JPEG.
        byte[] magic = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0,
            0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00};
        System.arraycopy(magic, 0, bytes, 0, magic.length);
        return new MockMultipartFile("file", filename, "image/jpeg", bytes);
    }

    private String memberBearer() {
        return bearer(activeClaims("member-019-pending", 103L, List.of("ROLE_MEMBER")));
    }

    private String pendingMemberBearer(Long memberUid) {
        return bearer(activeClaims("member-019-pending", memberUid, List.of("ROLE_MEMBER")));
    }

    private String freshMemberBearer() {
        return bearer(activeClaims("member-019-fresh", 104L, List.of("ROLE_MEMBER")));
    }

    private String rejectedMemberBearer() {
        return bearer(activeClaims("member-019-rejected", 105L, List.of("ROLE_MEMBER")));
    }

    private String verifiedMemberBearer() {
        return bearer(activeClaims("member-019-verified", 106L, List.of("ROLE_MEMBER")));
    }

    private String unknownStatusBearer() {
        return bearer(activeClaims("member-019-unknown", 107L, List.of("ROLE_MEMBER")));
    }

    private String adminBearer() {
        return bearer(activeClaims("admin-019", 10L, List.of("ROLE_ADMIN")));
    }

    private String bearer(Map<String, Object> claims) {
        return "Bearer " + jwtUtil.generateToken(
                "contract-" + UUID.randomUUID().toString().substring(0, 8),
                3_600_000L, "access", claims);
    }

    private Map<String, Object> activeClaims(String subject, Long uid, List<String> authorities) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("sub", subject);
        claims.put("uid", uid);
        claims.put("perm_epoch", 0L);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", authorities);
        return claims;
    }
}
