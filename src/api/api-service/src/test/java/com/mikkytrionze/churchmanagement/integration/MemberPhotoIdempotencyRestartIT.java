package com.mikkytrionze.churchmanagement.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.MemberProfileController;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.lang.reflect.Field;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;

/**
 * T080 (019-member-mobile-onboarding) red-green test for FR-116: a P3 photo retry
 * with the same {@code idempotencyKey} SHALL return the first {@code photoId} and
 * create no second media object even when both in-memory ledgers are empty, as
 * after a process restart. The persisted asset rows (deterministic per-key
 * storage token) are the durable ledger.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberPhotoIdempotencyRestartIT {

    // Redis-backed revocation checks. The real service fails closed when Redis is
    // undeterminable; this context has no Redis, so stub the checks to stay deterministic.
    @MockitoBean
    private TokenRevocationService tokenRevocationService;

    private static final String PHOTO_URL = "/api/v1/members/me/profile/photo";

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired MemberProfileController profileController;
    @Autowired MemberMediaService mediaService;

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
                .name("Restart Church").address("1 Restart Way").status("ACTIVE").churchType("PARENT")
                .build());
        member = memberRepository.save(Member.builder()
                .tel("08039990001").firstName("Restart").lastName("Ledger").middleName("T")
                .emailAddress("restart.ledger@example.test").gender(Gender.FEMALE)
                .church(church).userId(410L).build());
    }

    @Test
    void photoRetryWithClearedLedgers_returnsFirstPhotoIdWithNoSecondMediaObject() throws Exception {
        String idempotencyKey = "upload-" + UUID.randomUUID();
        byte[] content = jpegBytes(20 * 1024);

        MvcResult first = upload(content, idempotencyKey)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photoId").exists())
                .andReturn();
        String firstBody = first.getResponse().getContentAsString();
        long mediaBefore = mediaCountForOwner();

        // Emulate a process restart: both in-memory ledgers are empty while the
        // persisted asset rows survive.
        clearLedger(MemberProfileController.class, profileController, "photoIdempotency");
        clearLedger(MemberMediaService.class, mediaService, "completedUploads");

        MvcResult retry = upload(content, idempotencyKey)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photoId").exists())
                .andReturn();

        assertThat(retry.getResponse().getContentAsString())
                .as("restart retry returns the first photoId byte-identically")
                .isEqualTo(firstBody);
        assertThat(mediaCountForOwner())
                .as("restart retry creates no second media object")
                .isEqualTo(mediaBefore);
    }

    private org.springframework.test.web.servlet.ResultActions upload(byte[] content, String key)
            throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "passport.jpg", "image/jpeg", content);
        return mockMvc.perform(multipart(PHOTO_URL)
                .file(file)
                .param("consent", "true")
                .param("idempotencyKey", key)
                .header("Authorization", "Bearer " + token(member)));
    }

    private long mediaCountForOwner() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_media_assets WHERE owner_member_id = ?", Long.class,
                member.getId());
        return count == null ? 0 : count;
    }

    private static void clearLedger(Class<?> type, Object bean, String fieldName) throws Exception {
        Object target = bean instanceof org.springframework.aop.framework.Advised advised
                ? advised.getTargetSource().getTarget()
                : bean;
        Field field = type.getDeclaredField(fieldName);
        field.setAccessible(true);
        ((Map<?, ?>) field.get(target)).clear();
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
