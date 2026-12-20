package com.mikkytrionze.churchmanagement.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;

/**
 * T038 [US2] Fail-first integration test for FR-116: a member submits a complete
 * profile, the network drops before a response arrives, and the member retries
 * with the same {@code idempotencyKey}. The retry SHALL create no duplicate
 * profile and no duplicate media object and SHALL return one final result.
 *
 * <p>Expected submit path (T044, profile-contract sections 5-6):
 * P3 {@code POST /api/v1/members/me/profile/photo} (multipart) and
 * P4 {@code POST /api/v1/members/me/profile/submit} (JSON with required
 * {@code idempotencyKey}). Church scope derives from server-side claims only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberSubmitIdempotencyIT {

    // Redis-backed revocation checks. The real service fails closed when Redis is
    // undeterminable; this context has no Redis, so stub the checks to stay deterministic.
    @MockitoBean
    private TokenRevocationService tokenRevocationService;

    private static final String PHOTO_URL = "/api/v1/members/me/profile/photo";
    private static final String SUBMIT_URL = "/api/v1/members/me/profile/submit";

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    private Church church;
    private Member member;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        church = churchRepository.save(Church.builder()
                .name("Idempotency Church").address("1 Retry Way").status("ACTIVE").churchType("PARENT")
                .build());
        member = memberRepository.save(Member.builder()
                .tel("08031112233").firstName("Idem").lastName("Potent").middleName("T")
                .emailAddress("idem.potent@example.test").gender(Gender.FEMALE)
                .church(church).userId(310L).build());
    }

    @Test
    void submitRetryWithSameIdempotencyKey_createsNoDuplicateProfileOrMedia() throws Exception {
        String idempotencyKey = "submit-" + UUID.randomUUID();
        long photoId = uploadPassportPhoto("upload-" + UUID.randomUUID());
        long mediaBefore = mediaCountForOwner();

        String submitBody = submitBody(photoId, idempotencyKey);

        MvcResult first = mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("pending_verification"))
                .andExpect(jsonPath("$.profileId").exists())
                .andReturn();
        String firstProfileId = first.getResponse().getContentAsString();

        // Network drop: the client never saw the first response, so it retries
        // the identical submit with the same idempotencyKey.
        MvcResult retry = mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("pending_verification"))
                .andExpect(jsonPath("$.profileId").exists())
                .andReturn();

        assertThat(retry.getResponse().getContentAsString())
                .as("idempotent retry returns the one final result, not a second profile")
                .isEqualTo(firstProfileId);
        assertThat(profileCountForMember())
                .as("retry creates no duplicate profile")
                .isEqualTo(1);
        assertThat(mediaCountForOwner())
                .as("retry creates no duplicate media object")
                .isEqualTo(mediaBefore);
    }

    private long uploadPassportPhoto(String uploadKey) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "passport.jpg", "image/jpeg", jpegBytes(20 * 1024));

        MvcResult result = mockMvc.perform(multipart(PHOTO_URL)
                        .file(file)
                        .param("consent", "true")
                        .param("idempotencyKey", uploadKey)
                        .header("Authorization", "Bearer " + token(member)))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.photoId").exists())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        long photoId = Long.parseLong(body.replaceAll("(?s).*\"photoId\"\\s*:\\s*(\\d+).*", "$1"));
        assertThat(photoId).as("P3 upload returns a usable photoId").isPositive();
        return photoId;
    }

    private String submitBody(long photoId, String idempotencyKey) {
        return """
                {"displayName":"Idem Potent","phone":"+2348031112233",
                 "email":"idem.potent@example.test","street":"1 Retry Way",
                 "city":"Lagos","state":"Lagos","country":"Nigeria","postalCode":"100001",
                 "baptismStatus":"baptized","baptismDate":"2020-05-01","baptismPlace":"Grace Church",
                 "communicantStatus":"communicant","communicantDate":"2021-06-01",
                 "communicantPlace":"Grace Church","photoId":%d,"idempotencyKey":"%s"}
                """.formatted(photoId, idempotencyKey);
    }

    private long profileCountForMember() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_profiles WHERE member_id = ?", Long.class, member.getId());
        return count == null ? 0 : count;
    }

    private long mediaCountForOwner() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_media_assets WHERE owner_member_id = ?", Long.class,
                member.getId());
        return count == null ? 0 : count;
    }

    private byte[] jpegBytes(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        bytes[3] = (byte) 0xE0;
        return bytes;
    }

    private String token(Member target) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", target.getUserId());
        claims.put("churchId", church.getId());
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
