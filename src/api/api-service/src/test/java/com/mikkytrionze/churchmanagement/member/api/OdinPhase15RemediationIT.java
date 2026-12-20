package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;

/**
 * Phase 15 Odin remediation pins (T172, T175, T176, T182-T185, T192-T194).
 * Failing-first: each test pins the required behavior before the fix.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class OdinPhase15RemediationIT {

    // Redis-backed revocation checks. The real service fails closed when Redis is
    // undeterminable; this context has no Redis, so stub the checks to stay deterministic.
    @MockitoBean
    private TokenRevocationService tokenRevocationService;

    private static final String APPROVE_URL = "/api/v1/members/verification/approve";
    private static final String REJECT_URL = "/api/v1/members/verification/reject";
    private static final String STATUS_URL = "/api/v1/members/me/verification/status";
    private static final String DRAFT_URL = "/api/v1/members/me/profile/draft";
    private static final String RESUBMIT_URL = "/api/v1/members/me/verification/resubmit";
    private static final String PHOTO_URL = "/api/v1/members/me/profile/photo";
    private static final String SUBMIT_URL = "/api/v1/members/me/profile/submit";

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;
    @Autowired MemberVerificationStatusRepository verificationStatusRepository;
    @Autowired UserChurchScopeRepository userChurchScopeRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    private Church churchA;
    private Church churchB;
    private Member adminA;
    private Member targetB;
    private Member pendingMember;
    private Member rejectedMember;

    @BeforeEach
    void setUp() {        jdbcTemplate.execute("DELETE FROM member_photo_idempotency_keys");
        jdbcTemplate.execute("DELETE FROM member_audit_events");
        jdbcTemplate.execute("DELETE FROM member_profiles");
        jdbcTemplate.execute("DELETE FROM member_media_assets");
        verificationStatusRepository.deleteAll();
        memberRepository.deleteAll();
        userChurchScopeRepository.deleteAll();
        churchRepository.deleteAll();

        churchA = churchRepository.save(Church.builder()
                .name("Odin Church A").address("1 Odin Way").status("ACTIVE").churchType("PARENT").build());
        churchB = churchRepository.save(Church.builder()
                .name("Odin Church B").address("2 Odin Way").status("ACTIVE").churchType("PARENT").build());
        adminA = memberRepository.save(Member.builder()
                .tel("+234800000011").firstName("Odin").lastName("AdminA").middleName("T")
                .emailAddress("odin.admina@example.test").gender(Gender.MALE)
                .church(churchA).userId(801L).build());
        // Explicit scope row: adminA administers church A only.
        userChurchScopeRepository.save(UserChurchScope.builder()
                .userId(adminA.getUserId()).church(churchA).build());
        targetB = memberRepository.save(Member.builder()
                .tel("+234800000022").firstName("Odin").lastName("TargetB").middleName("T")
                .emailAddress("odin.targetb@example.test").gender(Gender.FEMALE)
                .church(churchB).userId(802L).build());
        pendingMember = memberRepository.save(Member.builder()
                .tel("+234800000033").firstName("Odin").lastName("Pending").middleName("T")
                .emailAddress("odin.pending@example.test").gender(Gender.MALE)
                .church(churchA).userId(803L).build());
        rejectedMember = memberRepository.save(Member.builder()
                .tel("+234800000044").firstName("Odin").lastName("Rejected").middleName("T")
                .emailAddress("odin.rejected@example.test").gender(Gender.FEMALE)
                .church(churchA).userId(804L).build());
        seedStatus(targetB.getId(), MemberVerificationStatus.PENDING_VERIFICATION);
        seedStatus(pendingMember.getId(), MemberVerificationStatus.PENDING_VERIFICATION);
        seedStatus(rejectedMember.getId(), MemberVerificationStatus.REJECTED);
    }

    /**
     * Odin IT hygiene: the shared H2 survives across test classes in one JVM.
     * This suite is the only one writing {@code user_church_scopes} rows, and
     * keyed uploads also leave ledger rows behind (other photo suites roll
     * back via {@code @Transactional}, this one commits). Clearing everything
     * this suite owns keeps every sibling suite's cleanup free of FK
     * violations regardless of class order.
     */
    @AfterEach
    void tearDown() {
        jdbcTemplate.execute("DELETE FROM member_photo_idempotency_keys");
        jdbcTemplate.execute("DELETE FROM member_audit_events");
        jdbcTemplate.execute("DELETE FROM member_profiles");
        jdbcTemplate.execute("DELETE FROM member_media_assets");
        verificationStatusRepository.deleteAll();
        memberRepository.deleteAll();
        userChurchScopeRepository.deleteAll();
        churchRepository.deleteAll();
    }

    // T172 C1: admin of church A approving member of church B -> 403, no change.
    @Test
    void t172_adminOfChurchAApprovingMemberOfChurchB_isDenied() throws Exception {
        long auditBefore = auditCountFor(targetB.getId());
        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", "Bearer " + adminToken(adminA, churchA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":" + targetB.getId() + ",\"churchId\":" + churchB.getId()
                                + ",\"idempotencyKey\":\"odin-t172-" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("CROSS_CHURCH_DENIED"));
        assertThat(currentStatusOf(targetB.getId())).isEqualTo(MemberVerificationStatus.PENDING_VERIFICATION);
        assertThat(auditCountFor(targetB.getId())).isEqualTo(auditBefore);
    }

    // T172 allow-side: a church-scoped admin acting inside their own church succeeds.
    @Test
    void t172_sameChurchAdminApprove_isAllowed() throws Exception {
        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", "Bearer " + adminToken(adminA, churchA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":" + pendingMember.getId() + ",\"churchId\":" + churchA.getId()
                                + ",\"idempotencyKey\":\"odin-t172-allow-" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newStatus").value("verified"));
    }

    // T182 M5: anonymous approve/reject -> 401.
    @Test
    void t182_anonymousApprove_is401() throws Exception {
        mockMvc.perform(post(APPROVE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":" + pendingMember.getId() + ",\"churchId\":" + churchA.getId() + "}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
    }

    @Test
    void t182_anonymousReject_is401() throws Exception {
        mockMvc.perform(post(REJECT_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":" + pendingMember.getId() + ",\"churchId\":" + churchA.getId()
                                + ",\"reasons\":[\"blurry\"]}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHENTICATED"));
    }

    // T175 H3: replay only when target still matches current status.
    @Test
    void t175_staleReplayAfterStatusMove_isNotReturned() throws Exception {
        String idempotencyKey = "odin-t175-" + UUID.randomUUID();
        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", "Bearer " + globalAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":" + pendingMember.getId() + ",\"churchId\":" + churchA.getId()
                                + ",\"idempotencyKey\":\"" + idempotencyKey + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newStatus").value("verified"));
        // Status moved away from the replay target afterwards.
        seedStatus(pendingMember.getId(), MemberVerificationStatus.REJECTED);
        mockMvc.perform(post(APPROVE_URL)
                        .header("Authorization", "Bearer " + globalAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":" + pendingMember.getId() + ",\"churchId\":" + churchA.getId()
                                + ",\"idempotencyKey\":\"" + idempotencyKey + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
    }

    // T176 H4: audit unique key exists + duplicate returns replay, one row.
    @Test
    void t176_auditIdempotencyKey_hasUniqueConstraint() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE TABLE_NAME='MEMBER_AUDIT_EVENTS' AND CONSTRAINT_TYPE='UNIQUE'",
                Integer.class);
        assertThat(count == null ? 0 : count).as("audit idempotency unique constraint").isPositive();
    }

    // T176 H4: two same-key submits -> one profile row, one audit row, identical bodies.
    @Test
    void t176_sameKeySubmits_createOneProfileAndOneAudit() throws Exception {
        Member fresh = memberRepository.save(Member.builder()
                .tel("+234800000088").firstName("Odin").lastName("Fresh176").middleName("T")
                .emailAddress("odin.fresh176@example.test").gender(Gender.MALE)
                .church(churchA).userId(809L).build());
        long photoId = uploadPhotoAs(fresh, "odin-t176-photo-" + UUID.randomUUID());
        String idempotencyKey = "odin-t176-" + UUID.randomUUID();
        String body = submitBody("+234800000088", "odin.fresh176@example.test", photoId, idempotencyKey);
        MvcResult first = mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + memberToken(fresh))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("pending_verification"))
                .andReturn();
        MvcResult retry = mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + memberToken(fresh))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(retry.getResponse().getContentAsString())
                .as("same-key submit retry returns the identical body")
                .isEqualTo(first.getResponse().getContentAsString());
        assertThat(profileCountFor(fresh.getId()))
                .as("same-key submits create one profile row").isEqualTo(1);
        assertThat(auditCountFor(fresh.getId()))
                .as("same-key submits create one audit row").isEqualTo(1);
    }

    private long profileCountFor(long memberId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_profiles WHERE member_id = ?", Long.class, memberId);
        return count == null ? 0 : count;
    }

    // T183 M6: missing vs foreign photoId -> same 422 shape.
    @Test
    void t183_missingAndForeignPhotoId_shareUniform422() throws Exception {
        // Foreign owner must be lock-free (pending profiles reject uploads);
        // adminA has no status row (onboarding_incomplete) so the upload succeeds.
        long foreignPhoto = uploadPhotoAs(adminA, "odin-t183-owner-" + UUID.randomUUID());
        // Missing photo id.
        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + memberToken(rejectedMember))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody("+234800000099", "odin.t183.missing@example.test", 999999999L,
                                "odin-t183-missing-" + UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.photoId").exists());
        // Foreign photo id (owned by another member) -> same 422 shape, never 403.
        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + memberToken(rejectedMember))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody("+234800000098", "odin.t183.foreign@example.test", foreignPhoto,
                                "odin-t183-foreign-" + UUID.randomUUID())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.photoId").exists());
    }

    // T184 M7: explicit null postalCode must not silently clear.
    @Test
    void t184_explicitNullPostalCode_keepsOldValue() throws Exception {
        mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", "Bearer " + memberToken(rejectedMember))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postalCode\":\"100001\",\"idempotencyKey\":\"odin-t184-a-" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postalCode").value("100001"));
        // Explicit null must not wipe the saved value (ignore or 422, never silent clear).
        MvcResult result = mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", "Bearer " + memberToken(rejectedMember))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"postalCode\":null,\"idempotencyKey\":\"odin-t184-b-" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        assertThat(body).as("explicit null postalCode keeps old value").contains("100001");
    }

    // T185 M8: two same-key uploads -> one media row, identical photoId.
    @Test
    void t185_sameKeyPhotoUploads_createOneMediaRow() throws Exception {
        String idempotencyKey = "odin-t185-" + UUID.randomUUID();
        long first = uploadPhotoAs(rejectedMember, idempotencyKey);
        long second = uploadPhotoAs(rejectedMember, idempotencyKey);
        assertThat(second).as("idempotent photo replay returns first photoId").isEqualTo(first);
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_media_assets WHERE owner_member_id=? AND deleted=false",
                Long.class, rejectedMember.getId());
        assertThat(count == null ? 0 : count).isEqualTo(1);
    }

    // T192 L5: unknown stored status normalizes to onboarding_incomplete.
    @Test
    void t192_unknownStoredStatus_normalizesToOnboardingIncomplete() throws Exception {
        Member stranger = memberRepository.save(Member.builder()
                .tel("+234800000077").firstName("Odin").lastName("Strange").middleName("T")
                .emailAddress("odin.strange@example.test").gender(Gender.MALE)
                .church(churchA).userId(807L).build());
        seedStatus(stranger.getId(), "archived");
        mockMvc.perform(get(STATUS_URL).header("Authorization", "Bearer " + memberToken(stranger)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("onboarding_incomplete"));
    }

    // T193 L6: full-token hashing (long keys sharing a suffix must not collide).
    @Test
    void t193_longKeysSharingSuffix_doNotCollide() throws Exception {
        String suffix = "-same-suffix-" + UUID.randomUUID();
        String prefixA = "a".repeat(100) + suffix;
        String prefixB = "b".repeat(100) + suffix;
        long idA = uploadPhotoAs(rejectedMember, "odin-t193-" + prefixA);
        long idB = uploadPhotoAs(rejectedMember, "odin-t193-" + prefixB);
        assertThat(idB).as("distinct full keys map to distinct assets").isNotEqualTo(idA);
    }

    // T175 H3 reject-side: same key after the status moved is not a replay.
    @Test
    void t175_rejectStaleReplayAfterStatusMove_isNotReturned() throws Exception {
        String idempotencyKey = "odin-t175-reject-" + UUID.randomUUID();
        mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", "Bearer " + globalAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":" + pendingMember.getId() + ",\"churchId\":" + churchA.getId()
                                + ",\"reasons\":[\"blurry\"],\"idempotencyKey\":\"" + idempotencyKey + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newStatus").value("rejected"));
        // Move away from the replay target: the same key must not replay a rejection
        // for a member that is no longer rejected.
        seedStatus(pendingMember.getId(), MemberVerificationStatus.VERIFIED);
        mockMvc.perform(post(REJECT_URL)
                        .header("Authorization", "Bearer " + globalAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":" + pendingMember.getId() + ",\"churchId\":" + churchA.getId()
                                + ",\"reasons\":[\"blurry\"],\"idempotencyKey\":\"" + idempotencyKey + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
    }

    // T175 H3 resubmit-side: same key after the status left pending is gated, not replayed.
    @Test
    void t175_resubmitStaleReplayAfterStatusMove_isGated() throws Exception {
        long photoId = uploadPhotoAs(rejectedMember, "odin-t175-rphoto-" + UUID.randomUUID());
        String idempotencyKey = "odin-t175-resubmit-" + UUID.randomUUID();
        String body = resubmitBody(photoId, idempotencyKey);
        mockMvc.perform(post(RESUBMIT_URL)
                        .header("Authorization", "Bearer " + memberToken(rejectedMember))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newStatus").value("pending_verification"));
        seedStatus(rejectedMember.getId(), MemberVerificationStatus.VERIFIED);
        mockMvc.perform(post(RESUBMIT_URL)
                        .header("Authorization", "Bearer " + memberToken(rejectedMember))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("STATUS_GATED"));
    }

    // T184 M7: explicit nulls across every optional field keep the saved values.
    @Test
    void t184_explicitNullsKeepSavedValuesForAllOptionalFields() throws Exception {
        mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", "Bearer " + memberToken(rejectedMember))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"postalCode":"100001","baptismStatus":"baptized",
                                 "baptismDate":"2020-04-12","baptismPlace":"Grace Cathedral",
                                 "communicantStatus":"communicant","communicantDate":"2021-06-06",
                                 "communicantPlace":"Grace Hall",
                                 "idempotencyKey":"odin-t184-full-a-__KEY__"}
                                """.replace("__KEY__", UUID.randomUUID().toString())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postalCode").value("100001"));
        MvcResult result = mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", "Bearer " + memberToken(rejectedMember))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"postalCode":null,"baptismStatus":null,"baptismDate":null,
                                 "baptismPlace":null,"communicantStatus":null,
                                 "communicantDate":null,"communicantPlace":null,
                                 "idempotencyKey":"odin-t184-full-b-__KEY__"}
                                """.replace("__KEY__", UUID.randomUUID().toString())))
                .andExpect(status().isOk())
                .andReturn();
        String response = result.getResponse().getContentAsString();
        assertThat(response).as("explicit null postalCode keeps old value").contains("100001");
        assertThat(response).as("explicit null baptismStatus keeps old value").contains("baptized");
        assertThat(response).as("explicit null baptismDate keeps old value").contains("2020-04-12");
        assertThat(response).as("explicit null baptismPlace keeps old value").contains("Grace Cathedral");
        assertThat(response).as("explicit null communicantStatus keeps old value").contains("communicant");
        assertThat(response).as("explicit null communicantDate keeps old value").contains("2021-06-06");
        assertThat(response).as("explicit null communicantPlace keeps old value").contains("Grace Hall");
    }

    // T184 M7: explicit null on a required field stays a 422 listing the field.
    @Test
    void t184_explicitNullRequiredField_is422() throws Exception {
        mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", "Bearer " + memberToken(rejectedMember))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":null,\"idempotencyKey\":\"odin-t184-req-"
                                + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.displayName").exists());
    }

    // T194 L7: a keyed upload against a locked profile is denied at the re-check.
    @Test
    void t194_keyedLockedUploadWhilePending_isDenied() throws Exception {
        mockMvc.perform(multipart(PHOTO_URL)
                        .file(new MockMultipartFile(
                                "file", "passport.jpg", "image/jpeg", jpegBytes(20 * 1024)))
                        .param("consent", "true")
                        .param("idempotencyKey", "odin-t194-" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + memberToken(pendingMember)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("STATUS_LOCKED"));
    }

    // T192 L5: explicit stored rows normalize (verified locks, onboarding stays editable).
    @Test
    void t192_explicitStoredRowsNormalize() throws Exception {
        Member verifiedOne = memberRepository.save(Member.builder()
                .tel("+234800000078").firstName("Odin").lastName("VerifiedRow").middleName("T")
                .emailAddress("odin.verifiedrow@example.test").gender(Gender.FEMALE)
                .church(churchA).userId(810L).build());
        seedStatus(verifiedOne.getId(), MemberVerificationStatus.VERIFIED);
        mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", "Bearer " + memberToken(verifiedOne))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"street\":\"1 Keep Way\",\"idempotencyKey\":\"odin-t192-v-"
                                + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("STATUS_LOCKED"));

        Member onboardingOne = memberRepository.save(Member.builder()
                .tel("+234800000079").firstName("Odin").lastName("OnboardingRow").middleName("T")
                .emailAddress("odin.onboardingrow@example.test").gender(Gender.MALE)
                .church(churchA).userId(811L).build());
        seedStatus(onboardingOne.getId(), MemberVerificationStatus.ONBOARDING_INCOMPLETE);
        mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", "Bearer " + memberToken(onboardingOne))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"street\":\"1 Keep Way\",\"idempotencyKey\":\"odin-t192-o-"
                                + UUID.randomUUID() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.street").value("1 Keep Way"));
    }

    private String resubmitBody(long photoId, String idempotencyKey) {
        return """
                {"profileData":{"displayName":"Odin Rejected","phone":"+234800000044",
                  "email":"odin.rejected@example.test","street":"1 Odin Way",
                  "city":"Lagos","state":"Lagos","country":"Nigeria","postalCode":"100001",
                  "baptismStatus":"baptized","baptismDate":"2020-04-12",
                  "baptismPlace":"Odin Church","communicantStatus":"communicant",
                  "communicantDate":"2021-06-06","communicantPlace":"Odin Church",
                  "photoId":__PHOTO__},
                 "photoId":__PHOTO__,"idempotencyKey":"__KEY__"}
                """.replace("__PHOTO__", String.valueOf(photoId)).replace("__KEY__", idempotencyKey);
    }

    private byte[] validJpg(String filename, int size) {
        return jpegBytes(size);
    }

    private void seedStatus(Long memberId, String statusValue) {
        MemberVerificationStatus row = verificationStatusRepository.findById(memberId)
                .orElseGet(() -> MemberVerificationStatus.builder().memberId(memberId).build());
        row.setStatus(statusValue);
        row.setEffectiveAt(LocalDateTime.now());
        verificationStatusRepository.saveAndFlush(row);
    }

    private String currentStatusOf(long memberId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM member_verification_status WHERE member_id = ?", String.class, memberId);
    }

    private long auditCountFor(long memberId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events WHERE subject_member_id = ?", Long.class, memberId);
        return count == null ? 0 : count;
    }

    private long uploadPhotoAs(Member owner, String idempotencyKey) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "passport.jpg", "image/jpeg", jpegBytes(20 * 1024));
        MvcResult result = mockMvc.perform(multipart(PHOTO_URL)
                        .file(file)
                        .param("consent", "true")
                        .param("idempotencyKey", idempotencyKey)
                        .header("Authorization", "Bearer " + memberToken(owner)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photoId").exists())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s).*\"photoId\"\\s*:\\s*(\\d+).*", "$1"));
    }

    private byte[] jpegBytes(int size) {
        byte[] bytes = new byte[size];
        byte[] magic = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00};
        System.arraycopy(magic, 0, bytes, 0, magic.length);
        return bytes;
    }

    private String submitBody(String phone, String email, long photoId, String idempotencyKey) {
        return """
                {"displayName":"Odin T183","phone":"%s",
                 "email":"%s","street":"1 Odin Way",
                 "city":"Lagos","state":"Lagos","country":"Nigeria","postalCode":"100001",
                 "baptismStatus":"baptized","baptismDate":"2020-05-01","baptismPlace":"Odin Church",
                 "communicantStatus":"communicant","communicantDate":"2021-06-01",
                 "communicantPlace":"Odin Church","photoId":%d,"idempotencyKey":"%s"}
                """.formatted(phone, email, photoId, idempotencyKey);
    }

    private String memberToken(Member target) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", target.getUserId());
        claims.put("churchId", target.getChurch().getId());
        claims.put("perm_epoch", 0L);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", List.of("PROFILE:READ", "PROFILE:UPDATE"));
        return jwtUtil.generateToken(target.getTel(), 3_600_000L, "access", claims);
    }

    private String adminToken(Member admin, Church scope) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", admin.getUserId());
        claims.put("churchId", scope.getId());
        claims.put("perm_epoch", 0L);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", List.of("ROLE_ADMIN", "MEMBERS:READ", "MEMBERS:UPDATE"));
        return jwtUtil.generateToken(admin.getTel(), 3_600_000L, "access", claims);
    }

    private String globalAdminToken() {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", 900L);
        claims.put("churchId", churchA.getId());
        claims.put("perm_epoch", 0L);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", List.of("ROLE_ADMIN", "MEMBERS:READ", "MEMBERS:UPDATE"));
        return jwtUtil.generateToken("odin.global.admin", 3_600_000L, "access", claims);
    }
}
