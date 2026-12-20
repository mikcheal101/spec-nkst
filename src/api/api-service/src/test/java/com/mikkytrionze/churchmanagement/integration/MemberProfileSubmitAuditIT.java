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
 * T093 (019-member-mobile-onboarding): P4 submit must emit exactly one
 * {@code STATUS_CHANGE onboarding_incomplete -> pending_verification} audit row
 * on first-commit (FR-115/FR-315), matching the V3/V4/V5 exact-count behavior.
 *
 * <p>An idempotent replay with the same {@code idempotencyKey} must return the
 * stored result byte-for-byte and write zero additional audit rows; an invalid
 * submit must write zero rows and change no verification state.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberProfileSubmitAuditIT {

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
        jdbcTemplate.execute("DELETE FROM member_audit_events");
        jdbcTemplate.execute("DELETE FROM member_verification_status");
        jdbcTemplate.execute("DELETE FROM member_profiles");
        jdbcTemplate.execute("DELETE FROM member_media_assets");
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        church = churchRepository.save(Church.builder()
                .name("Submit Audit Church " + UUID.randomUUID()).address("1 Audit Way")
                .status("ACTIVE").churchType("PARENT").build());
        member = memberRepository.save(Member.builder()
                .tel("+234810000901").firstName("Audit").lastName("First").middleName("T")
                .emailAddress("audit.first." + UUID.randomUUID() + "@example.test")
                .gender(Gender.FEMALE).church(church).userId(901L).build());
    }

    @Test
    void submitFirstCommit_writesExactlyOneStatusChangeAudit() throws Exception {
        long photoId = uploadPassportPhoto("upload-" + UUID.randomUUID());
        String key = "submit-audit-" + UUID.randomUUID();

        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitBody(photoId, key)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("pending_verification"));

        assertThat(auditCountFor(member.getId()))
                .as("P4 first-commit writes exactly one audit row")
                .isEqualTo(1);
        Map<String, Object> row = soleAuditRowFor(member.getId());
        assertThat(row.get("event_type")).as("audit event_type").isEqualTo("STATUS_CHANGE");
        assertThat(row.get("prior_status")).as("audit prior_status")
                .isEqualTo("onboarding_incomplete");
        assertThat(row.get("new_status")).as("audit new_status")
                .isEqualTo("pending_verification");
        assertThat(row.get("outcome")).as("audit outcome").isEqualTo("SUCCESS");
    }

    @Test
    void submitIdempotentReplay_writesZeroAdditionalAudit() throws Exception {
        long photoId = uploadPassportPhoto("upload-" + UUID.randomUUID());
        String key = "submit-audit-" + UUID.randomUUID();
        String body = submitBody(photoId, key);

        MvcResult first = mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(auditCountFor(member.getId())).isEqualTo(1);

        MvcResult retry = mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(retry.getResponse().getContentAsString())
                .as("idempotent replay returns the stored result byte-for-byte")
                .isEqualTo(first.getResponse().getContentAsString());
        assertThat(auditCountFor(member.getId()))
                .as("idempotent replay writes zero additional audit rows")
                .isEqualTo(1);
    }

    @Test
    void submitInvalidBody_writesZeroAuditAndKeepsStatus() throws Exception {
        String body = """
                {"displayName":"","idempotencyKey":"submit-audit-%s"}
                """.formatted(UUID.randomUUID());

        mockMvc.perform(post(SUBMIT_URL)
                        .header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity());

        assertThat(auditCountFor(member.getId()))
                .as("invalid submit writes zero audit rows")
                .isEqualTo(0);
        assertThat(verificationStatusFor(member.getId()))
                .as("invalid submit changes no verification state")
                .isNull();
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
        return Long.parseLong(body.replaceAll("(?s).*\"photoId\"\\s*:\\s*(\\d+).*", "$1"));
    }

    private String submitBody(long photoId, String idempotencyKey) {
        return """
                {"displayName":"Audit First","phone":"+234810000901",
                 "email":"%s","street":"1 Audit Way",
                 "city":"Lagos","state":"Lagos","country":"Nigeria","postalCode":"100001",
                 "baptismStatus":"baptized","baptismDate":"2020-05-01","baptismPlace":"Grace Church",
                 "communicantStatus":"communicant","communicantDate":"2021-06-01",
                 "communicantPlace":"Grace Church","photoId":%d,"idempotencyKey":"%s"}
                """.formatted(member.getEmailAddress(), photoId, idempotencyKey);
    }

    private long auditCountFor(long memberId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events WHERE subject_member_id = ?",
                Long.class, memberId);
        return count == null ? 0 : count;
    }

    private Map<String, Object> soleAuditRowFor(long memberId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT * FROM member_audit_events WHERE subject_member_id = ?", memberId);
        assertThat(rows).hasSize(1);
        Map<String, Object> lowered = new HashMap<>();
        rows.get(0).forEach((key, value) -> lowered.put(key.toLowerCase(), value));
        return lowered;
    }

    private String verificationStatusFor(long memberId) {
        List<String> rows = jdbcTemplate.queryForList(
                "SELECT status FROM member_verification_status WHERE member_id = ?",
                String.class, memberId);
        return rows.isEmpty() ? null : rows.get(0);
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
