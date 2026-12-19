package com.mikkytrionze.churchmanagement.integration;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;

/**
 * T079 (019-member-mobile-onboarding) red-green test for FR-102: {@code postalCode} is
 * required at P4 submit exactly when the selected country uses postal codes, and
 * optional otherwise.
 *
 * <ul>
 *   <li>Nigeria uses postal codes: a submit without {@code postalCode} fails with
 *   {@code 422 VALIDATION_FAILED} naming {@code postalCode}.</li>
 *   <li>Nigeria with a {@code postalCode} submits to {@code pending_verification}.</li>
 *   <li>Uganda has no national postcode system: a submit without {@code postalCode}
 *   still succeeds.</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberPostalCodeIT {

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
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private Church church;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM member_audit_events");
        jdbcTemplate.execute("DELETE FROM member_verification_status");
        jdbcTemplate.execute("DELETE FROM member_profiles");
        jdbcTemplate.execute("DELETE FROM member_media_assets");
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        church = churchRepository.save(Church.builder()
                .name("Postal Church").address("1 Postal Way").status("ACTIVE").churchType("PARENT")
                .build());
    }

    @Test
    void submitWithoutPostalCodeForNigeria_returns422NamingPostalCode() throws Exception {
        Member member = newMember(401L, "08040000001", "postal.missing@example.test");

        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody(1L, "postal-" + UUID.randomUUID(), "Nigeria", null,
                                "+2348040000001", "postal.missing@example.test")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fields.postalCode").exists());
    }

    @Test
    void submitWithPostalCodeForNigeria_returns200PendingVerification() throws Exception {
        Member member = newMember(402L, "08040000002", "postal.present@example.test");
        long photoId = uploadPassportPhoto(member, "upload-" + UUID.randomUUID());

        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody(photoId, "submit-" + UUID.randomUUID(), "Nigeria",
                                "100001", "+2348040000002", "postal.present@example.test")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("pending_verification"))
                .andExpect(jsonPath("$.profileId").exists());
    }

    @Test
    void submitWithoutPostalCodeForUganda_returns200PendingVerification() throws Exception {
        Member member = newMember(403L, "08040000003", "postal.uganda@example.test");
        long photoId = uploadPassportPhoto(member, "upload-" + UUID.randomUUID());

        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody(photoId, "submit-" + UUID.randomUUID(), "UG", null,
                                "+2348040000003", "postal.uganda@example.test")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("pending_verification"))
                .andExpect(jsonPath("$.profileId").exists());
    }

    private Member newMember(Long userId, String tel, String email) {
        return memberRepository.save(Member.builder()
                .tel(tel).firstName("Postal").lastName("Code").middleName("T")
                .emailAddress(email).gender(Gender.FEMALE)
                .church(church).userId(userId).build());
    }

    private long uploadPassportPhoto(Member member, String uploadKey) throws Exception {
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
        return Long.parseLong(body.replaceAll("(?s).*\"photoId\"\\s*:\\s*(\\d+).*", "$1"));
    }

    private String submitBody(long photoId, String idempotencyKey, String country,
            String postalCode, String phone, String email) {
        String postalField = postalCode == null ? "" : "\"postalCode\":\"" + postalCode + "\",";
        return """
                {"displayName":"Postal Code","phone":"%s",
                 "email":"%s","street":"1 Postal Way",
                 "city":"Lagos","state":"Lagos","country":"%s",%s
                 "baptismStatus":"baptized","baptismDate":"2020-05-01","baptismPlace":"Postal Church",
                 "communicantStatus":"communicant","communicantDate":"2021-06-01",
                 "communicantPlace":"Postal Church","photoId":%d,"idempotencyKey":"%s"}
                """.formatted(phone, email, country, postalField, photoId, idempotencyKey);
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
