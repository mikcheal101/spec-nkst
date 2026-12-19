package com.mikkytrionze.churchmanagement.contract;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * T037 — fail-first contract tests for {@code contracts/profile-contract.md} v1.0.0.
 *
 * <p>Covers P1 save draft, P2 resume, P3 photo upload, and P4 idempotent submit:
 * {@code 409 PHONE_CONFLICT}/{@code 409 EMAIL_CONFLICT} naming the conflicting field with
 * message "already exists" for duplicates in the SAME and in a DIFFERENT church (global
 * uniqueness), {@code 403 STATUS_LOCKED} on edit/resubmit while pending with no state
 * change, consent-false rejection per FR-123, {@code 413}/{@code 415}/{@code 422} with
 * field lists, and {@code 429} plus {@code Retry-After}.
 *
 * <p>Expected state: every test FAILS until T040–T044 implement the profile/media
 * endpoints, validators, and error envelope. Planned routes under test:
 * {@code PUT /api/v1/members/me/profile/draft} (P1),
 * {@code GET /api/v1/members/me/profile/draft} (P2),
 * {@code POST /api/v1/members/me/profile/photo} (P3),
 * {@code POST /api/v1/members/me/profile/submit} (P4).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
@Transactional
class MemberProfileContractTest {

    private static final String DRAFT_URL = "/api/v1/members/me/profile/draft";
    private static final String PHOTO_URL = "/api/v1/members/me/profile/photo";
    private static final String SUBMIT_URL = "/api/v1/members/me/profile/submit";

    private static final String PARTIAL_DRAFT = """
            {"street":"1 Grace Way","city":"Kampala","country":"UG",
             "idempotencyKey":"draft-intent-001"}
            """;

    /**
     * T044 fixture: submit template with a numeric {@code photoId} placeholder.
     * {@code photoId} is a BIGINT foreign key (data-model plus migration
     * {@code 003-member-onboarding}), so the opaque string from the original
     * fail-first fixture cannot resolve. The placeholder is filled per test from
     * a real P3 upload performed in {@link #setUp(TestInfo)}; assertions are
     * unchanged.
     */
    private static final String COMPLETE_SUBMIT_TEMPLATE = """
            {"displayName":"Grace Member","phone":"+256700100200",
             "email":"grace.member@example.test","street":"1 Grace Way",
             "city":"Kampala","state":"Central","country":"UG","postalCode":"256",
             "baptismStatus":"baptized","baptismDate":"2020-04-12",
             "baptismPlace":"Grace Cathedral","communicantStatus":"communicant",
             "communicantDate":"2021-06-06","communicantPlace":"Grace Cathedral",
             "photoId":%d,"idempotencyKey":"submit-intent-001"}
            """;

    /** Per-test submit body carrying the setup P3 upload's numeric photo id. */
    private String completeSubmit;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;
    @Autowired MemberProfileRepository memberProfileRepository;
    @Autowired MediaAssetRepository mediaAssetRepository;
    @Autowired MemberVerificationStatusRepository verificationStatusRepository;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    /**
     * T044 fixture seeding (setup only, zero assertion changes). The T042
     * service resolves members strictly from server claims with no
     * auto-provisioning, so every principal used below gets a real member row:
     * {@code uid 101} (default bearer), {@code uid 102} (fresh, no draft),
     * {@code uid 103} (pending_verification). Rollback isolation
     * ({@code @Transactional}) keeps tests independent.
     *
     * <p>Conflict members are seeded per test name because the suite pins both
     * sides: the complete/idempotent submits require {@code +256700100200} and
     * {@code grace.member@example.test} to be free, while the duplicate tests
     * require them (or the other-church email) to be taken.
     */
    @BeforeEach
    void setUp(TestInfo info) throws Exception {
        wipeChurchGraph();

        Church churchA = churchRepository.save(Church.builder()
                .name("Contract Church A").address("1 Contract Way").status("ACTIVE")
                .churchType("PARENT").build());
        Church churchB = churchRepository.save(Church.builder()
                .name("Contract Church B").address("2 Contract Way").status("ACTIVE")
                .churchType("PARENT").build());

        Member member = memberRepository.save(Member.builder()
                .tel("+234800000101").firstName("Contract").lastName("Member")
                .middleName("T").emailAddress("member.019@example.test").gender(Gender.MALE)
                .church(churchA).userId(101L).build());
        memberProfileRepository.save(MemberProfile.builder()
                .memberId(member.getId()).churchId(churchA.getId())
                .street("1 Grace Way").city("Kampala").country("UG")
                .completionFlag(false).idempotencyKey("seed-draft-019-001").build());
        memberRepository.save(Member.builder()
                .tel("+234800000102").firstName("Contract").lastName("Fresh")
                .middleName("T").emailAddress("member.019.fresh@example.test")
                .gender(Gender.FEMALE).church(churchA).userId(102L).build());
        Member pending = memberRepository.save(Member.builder()
                .tel("+234800000103").firstName("Contract").lastName("Pending")
                .middleName("T").emailAddress("member.019.pending@example.test")
                .gender(Gender.MALE).church(churchA).userId(103L).build());
        verificationStatusRepository.save(MemberVerificationStatus.builder()
                .memberId(pending.getId())
                .status(MemberVerificationStatus.PENDING_VERIFICATION)
                .effectiveAt(LocalDateTime.now()).actorId(103L).build());

        String testName = info.getTestMethod().map(Method::getName).orElse("");
        if (testName.contains("uplicatePhone")) {
            memberRepository.save(Member.builder()
                    .tel("+256700100200").firstName("Taken").lastName("Phone")
                    .middleName("T").emailAddress("phone.conflict@example.test")
                    .gender(Gender.MALE).church(churchA).userId(201L).build());
        }
        if (testName.contains("uplicateEmail")) {
            memberRepository.save(Member.builder()
                    .tel("+257700100200").firstName("Taken").lastName("Email")
                    .middleName("T").emailAddress("taken.in.other.church@example.test")
                    .gender(Gender.FEMALE).church(churchB).userId(202L).build());
        }

        long photoId = uploadSetupPhoto();
        completeSubmit = COMPLETE_SUBMIT_TEMPLATE.formatted(photoId);
    }

    /**
     * Every cached Spring context in this JVM shares the same H2 database, and
     * several non-transactional suites commit rows that reference churches. The
     * churches table self-references through {@code churches.church_id} (the
     * parent FK), so a committed parent/child pair survives child-table cleanup
     * and blocks {@code churchRepository.deleteAll()}. Null the parent links
     * first, clear the direct church children bottom-up, then the JPA-owned
     * member graph, and finally assert the graph is empty so a future leak
     * fails loudly instead of surfacing as a mysterious 401 downstream.
     */
    private void wipeChurchGraph() {
        clearChurchDependents();
        memberProfileRepository.deleteAll();
        mediaAssetRepository.deleteAll();
        verificationStatusRepository.deleteAll();
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        churchRepository.flush();
        assertChurchGraphIsEmpty();
    }

    private void clearChurchDependents() {
        // Break the churches self-reference before deleting any church row.
        jdbcTemplate.update("update churches set church_id = null");
        jdbcTemplate.update("delete from church_admin_outbox_events");
        jdbcTemplate.update("delete from subchurch_admin_assignment_audit");
        jdbcTemplate.update("delete from subchurch_admin_assignments");
        jdbcTemplate.update("delete from user_church_scopes");
        jdbcTemplate.update("delete from pastors");
        jdbcTemplate.update("delete from elders");
        jdbcTemplate.update("delete from deacons");
    }

    private void assertChurchGraphIsEmpty() {
        for (String table : CHURCH_GRAPH_TABLES) {
            Integer remaining = jdbcTemplate.queryForObject(
                    "select count(*) from " + table, Integer.class);
            assertEquals(0, remaining == null ? -1 : remaining,
                    table + " must be empty after the fixture wipe");
        }
    }

    /** Church graph wiped by {@link #wipeChurchGraph()}, including the self-referencing root. */
    private static final List<String> CHURCH_GRAPH_TABLES = List.of(
            "churches", "members", "member_profiles", "member_media_assets",
            "member_verification_status", "church_admin_outbox_events",
            "subchurch_admin_assignment_audit", "subchurch_admin_assignments",
            "user_church_scopes", "pastors", "elders", "deacons");

    /**
     * Regression: a committed parent/child church pair (another suite's
     * leftover) must not break the wipe. Runs without a test transaction so
     * the pair is really committed before the wipe, exactly like the shared-DB
     * leftovers the cleanup exists for.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void wipeClearsACommittedParentChildChurchPair() {
        Church parent = churchRepository.saveAndFlush(Church.builder()
                .name("Committed Parent " + UUID.randomUUID())
                .address("1 Parent Way").status("ACTIVE").churchType("PARENT").build());
        Church child = churchRepository.saveAndFlush(Church.builder()
                .name("Committed Child " + UUID.randomUUID())
                .address("2 Child Way").status("ACTIVE").churchType("SUB")
                .parentChurch(parent).build());

        wipeChurchGraph();

        assertFalse(churchRepository.existsById(parent.getId()));
        assertFalse(churchRepository.existsById(child.getId()));
    }

    /**
     * Obtains the numeric {@code photoId} for submit bodies through the real P3
     * flow (multipart upload as the default member). A fresh idempotency key per
     * test keeps the controller ledger free of cross-test replay hits.
     */
    private long uploadSetupPhoto() throws Exception {
        MvcResult result = mockMvc.perform(multipart(PHOTO_URL)
                        .file(validJpg("passport.jpg", 64 * 1024))
                        .param("consent", "true")
                        .param("idempotencyKey", "photo-setup-" + UUID.randomUUID())
                        .header("Authorization", memberBearer()))
                .andReturn();
        var response = result.getResponse();
        String body = response.getContentAsString();
        if (response.getStatus() != 201) {
            throw new AssertionError("Photo setup upload failed: status="
                    + response.getStatus()
                    + ", contentType=" + response.getContentType()
                    + ", wwwAuthenticate=" + response.getHeader("WWW-Authenticate")
                    + ", body=" + (body.length() > 500 ? body.substring(0, 500) : body));
        }
        try {
            Number photoId = com.jayway.jsonpath.JsonPath.read(body, "$.photoId");
            return photoId.longValue();
        } catch (RuntimeException malformed) {
            throw new AssertionError("Photo setup upload response has no numeric photoId: body="
                    + body, malformed);
        }
    }
    @MockitoBean MemberService memberService;
    @MockitoBean ChurchService churchService;
    @MockitoBean SubChurchAdminAssignmentService subChurchAdminAssignmentService;
    // Contract semantics do not depend on an ambient Redis: keep the token-revocation
    // checks deterministic so these fixed test claims cannot go stale mid-suite.
    @MockitoBean TokenRevocationService tokenRevocationService;

    // ---------------------------------------------------------------------------------
    // P1 — Save draft: 200 with completionState + missingFields, never changes status
    // ---------------------------------------------------------------------------------

    @Test
    void saveDraft_partialDraftReturns200WithCompletionState() throws Exception {
        mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PARTIAL_DRAFT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completionState").value("incomplete"))
                .andExpect(jsonPath("$.missingFields").isArray())
                .andExpect(jsonPath("$.missingFields", hasItem("displayName")))
                .andExpect(jsonPath("$.street").value("1 Grace Way"));
    }

    @Test
    void saveDraft_duplicatePhoneSameChurchReturns409PhoneConflict() throws Exception {
        String body = """
                {"phone":"+256700100200","idempotencyKey":"draft-intent-phone-001"}
                """;

        assertContractError(mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                409, "PHONE_CONFLICT", DRAFT_URL)
                .andExpect(jsonPath("$.conflictingField").value("phone"))
                .andExpect(jsonPath("$.message", containsString("already exists")));
    }

    @Test
    void saveDraft_duplicateEmailDifferentChurchReturns409EmailConflict() throws Exception {
        String body = """
                {"email":"taken.in.other.church@example.test",
                 "idempotencyKey":"draft-intent-email-001"}
                """;

        assertContractError(mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                409, "EMAIL_CONFLICT", DRAFT_URL)
                .andExpect(jsonPath("$.conflictingField").value("email"))
                .andExpect(jsonPath("$.message", containsString("already exists")));
    }

    @Test
    void saveDraft_lockedWhilePendingReturns403StatusLocked() throws Exception {
        assertContractError(mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", pendingMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PARTIAL_DRAFT)),
                403, "STATUS_LOCKED", DRAFT_URL)
                .andExpect(jsonPath("$.message", containsString("pending_verification")));
    }

    @Test
    void saveDraft_malformedFieldReturns422WithFieldList() throws Exception {
        String body = """
                {"email":"not-an-email","idempotencyKey":"draft-intent-bad-001"}
                """;

        assertContractError(mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                422, "VALIDATION_FAILED", DRAFT_URL)
                .andExpect(jsonPath("$.fields", hasKey("email")));
    }

    @Test
    void saveDraft_idempotentRetryAppliesOnce() throws Exception {
        String body = """
                {"street":"1 Grace Way","idempotencyKey":"draft-intent-replay-001"}
                """;

        ResultActions first = mockMvc.perform(put(DRAFT_URL)
                .header("Authorization", memberBearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completionState").exists());

        String firstBody = first.andReturn().getResponse().getContentAsString();

        mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(firstBody));
    }

    // ---------------------------------------------------------------------------------
    // P2 — Resume draft: 200 with saved values, empty state for a member with no draft
    // ---------------------------------------------------------------------------------

    @Test
    void resumeDraft_returns200WithSavedValuesAndPhotoPreview() throws Exception {
        mockMvc.perform(get(DRAFT_URL).header("Authorization", memberBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completionState").exists())
                .andExpect(jsonPath("$.missingFields").isArray())
                .andExpect(jsonPath("$.street").value("1 Grace Way"));
    }

    @Test
    void resumeDraft_memberWithNoDraftReturns200EmptyState() throws Exception {
        mockMvc.perform(get(DRAFT_URL).header("Authorization", freshMemberBearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completionState").value("incomplete"))
                .andExpect(jsonPath("$.missingFields").isArray());
    }

    // ---------------------------------------------------------------------------------
    // P3 — Upload photo: photoId, consent=true required, 413/415/422, idempotent replay
    // ---------------------------------------------------------------------------------

    @Test
    void uploadPhoto_validJpgReturnsPhotoId() throws Exception {
        mockMvc.perform(multipart(PHOTO_URL)
                        .file(validJpg("passport.jpg", 64 * 1024))
                        .param("consent", "true")
                        .param("idempotencyKey", "photo-intent-001")
                        .header("Authorization", memberBearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photoId").exists())
                .andExpect(jsonPath("$.sizeBytes").exists());
    }

    @Test
    void uploadPhoto_consentFalseIsRejected422() throws Exception {
        assertContractError(mockMvc.perform(multipart(PHOTO_URL)
                        .file(validJpg("passport.jpg", 64 * 1024))
                        .param("consent", "false")
                        .header("Authorization", memberBearer())),
                422, "VALIDATION_FAILED", PHOTO_URL)
                .andExpect(jsonPath("$.fields", hasKey("consent")));
    }

    @Test
    void uploadPhoto_txtTypeReturns415ListingAcceptedTypes() throws Exception {
        assertContractError(mockMvc.perform(multipart(PHOTO_URL)
                        .file(new MockMultipartFile("file", "notes.txt", "text/plain",
                                "not a photo".getBytes()))
                        .param("consent", "true")
                        .header("Authorization", memberBearer())),
                415, "UNSUPPORTED_MEDIA_TYPE", PHOTO_URL)
                .andExpect(jsonPath("$.message", containsString("JPG")));
    }

    @Test
    void uploadPhoto_largerThan5MbReturns413StatingLimit() throws Exception {
        assertContractError(mockMvc.perform(multipart(PHOTO_URL)
                        .file(validJpg("huge.jpg", (5 * 1024 * 1024) + 1))
                        .param("consent", "true")
                        .header("Authorization", memberBearer())),
                413, "FILE_TOO_LARGE", PHOTO_URL)
                .andExpect(jsonPath("$.message", containsString("5 MB")));
    }

    @Test
    void uploadPhoto_smallerThan10KbReturns422StatingMinimum() throws Exception {
        assertContractError(mockMvc.perform(multipart(PHOTO_URL)
                        .file(validJpg("tiny.jpg", 1024))
                        .param("consent", "true")
                        .header("Authorization", memberBearer())),
                422, "VALIDATION_FAILED", PHOTO_URL)
                .andExpect(jsonPath("$.message", containsString("10 KB")));
    }

    @Test
    void uploadPhoto_lockedWhilePendingReturns403StatusLocked() throws Exception {
        assertContractError(mockMvc.perform(multipart(PHOTO_URL)
                        .file(validJpg("passport.jpg", 64 * 1024))
                        .param("consent", "true")
                        .header("Authorization", pendingMemberBearer())),
                403, "STATUS_LOCKED", PHOTO_URL);
    }

    @Test
    void uploadPhoto_idempotentReplayReturnsFirstPhotoId() throws Exception {
        ResultActions first = mockMvc.perform(multipart(PHOTO_URL)
                        .file(validJpg("passport.jpg", 64 * 1024))
                        .param("consent", "true")
                        .param("idempotencyKey", "photo-intent-replay-001")
                        .header("Authorization", memberBearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photoId").exists());

        Object rawSetupPhotoId = com.jayway.jsonpath.JsonPath.read(
                first.andReturn().getResponse().getContentAsString(), "$.photoId");
        String photoId = String.valueOf(rawSetupPhotoId);

        mockMvc.perform(multipart(PHOTO_URL)
                        .file(validJpg("passport.jpg", 64 * 1024))
                        .param("consent", "true")
                        .param("idempotencyKey", "photo-intent-replay-001")
                        .header("Authorization", memberBearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photoId").value(Integer.valueOf(photoId)));
    }

    // ---------------------------------------------------------------------------------
    // P4 — Submit: 200 pending_verification, 409 global conflicts, 403 locked, 422 list
    // ---------------------------------------------------------------------------------

    @Test
    void submit_completeValidProfileReturns200PendingVerification() throws Exception {
        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeSubmit))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("pending_verification"))
                .andExpect(jsonPath("$.profileId").exists());
    }

    @Test
    void submit_missingRequiredFieldsReturns422ListingEachField() throws Exception {
        String body = """
                {"displayName":"Grace Member","idempotencyKey":"submit-intent-bad-001"}
                """;

        assertContractError(mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                422, "VALIDATION_FAILED", SUBMIT_URL)
                .andExpect(jsonPath("$.fields", hasKey("phone")))
                .andExpect(jsonPath("$.fields", hasKey("email")))
                .andExpect(jsonPath("$.fields", hasKey("photoId")));
    }

    @Test
    void submit_duplicatePhoneInSameChurchReturns409PhoneConflict() throws Exception {
        assertContractError(mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeSubmit)),
                409, "PHONE_CONFLICT", SUBMIT_URL)
                .andExpect(jsonPath("$.conflictingField").value("phone"))
                .andExpect(jsonPath("$.message", containsString("already exists")));
    }

    @Test
    void submit_duplicateEmailInDifferentChurchReturns409EmailConflict() throws Exception {
        String body = completeSubmit.replace("grace.member@example.test",
                "taken.in.other.church@example.test");

        assertContractError(mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)),
                409, "EMAIL_CONFLICT", SUBMIT_URL)
                .andExpect(jsonPath("$.conflictingField").value("email"))
                .andExpect(jsonPath("$.message", containsString("already exists")));
    }

    @Test
    void submit_resubmitWhilePendingReturns403StatusLockedWithNoDuplicate() throws Exception {
        assertContractError(mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", pendingMemberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completeSubmit)),
                403, "STATUS_LOCKED", SUBMIT_URL)
                .andExpect(jsonPath("$.message", containsString("pending_verification")));
    }

    @Test
    void submit_idempotentRetryCreatesNoDuplicateProfile() throws Exception {
        String body = completeSubmit.replace("submit-intent-001", "submit-intent-replay-001");

        ResultActions first = mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileId").exists());

        Object rawSetupProfileId = com.jayway.jsonpath.JsonPath.read(
                first.andReturn().getResponse().getContentAsString(), "$.profileId");
        String profileId = String.valueOf(rawSetupProfileId);

        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", memberBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileId").value(Integer.valueOf(profileId)))
                .andExpect(jsonPath("$.verificationStatus").value("pending_verification"));
    }

    // ---------------------------------------------------------------------------------
    // Cross-cutting: auth envelope and rate-limit contract
    // ---------------------------------------------------------------------------------

    @Test
    void unauthenticatedDraftSaveReturns401() throws Exception {
        assertContractError(mockMvc.perform(put(DRAFT_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PARTIAL_DRAFT)),
                401, "UNAUTHENTICATED", DRAFT_URL);
    }

    @Test
    void burstRespectsRateLimitContractWithRetryAfter() throws Exception {
        for (int i = 0; i < 25; i++) {
            ResultActions call = mockMvc.perform(get(DRAFT_URL)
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

    private ResultActions assertContractError(ResultActions actions, int status,
            String code, String path) throws Exception {
        return actions.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.error").value(code))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.requestId").exists());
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
        return bearer(activeClaims("member-019", 101L));
    }

    private String freshMemberBearer() {
        return bearer(activeClaims("member-019-fresh", 102L));
    }

    private String pendingMemberBearer() {
        return bearer(activeClaims("member-019-pending", 103L));
    }

    private String bearer(Map<String, Object> claims) {
        return "Bearer " + jwtUtil.generateToken(
                "contract-" + UUID.randomUUID().toString().substring(0, 8),
                3_600_000L, "access", claims);
    }

    private Map<String, Object> activeClaims(String subject, Long uid) {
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
        claims.put("authorities", List.of("ROLE_MEMBER"));
        return claims;
    }
}
