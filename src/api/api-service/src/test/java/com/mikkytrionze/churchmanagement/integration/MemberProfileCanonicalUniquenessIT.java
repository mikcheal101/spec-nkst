package com.mikkytrionze.churchmanagement.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;

/**
 * T097 (019-member-mobile-onboarding): global contact uniqueness must hold on
 * canonical phone/email columns with database unique constraints (FR-117/118),
 * not only on the read-then-write {@code findAll()} loop whose literal-string
 * check lets canonical {@code +234} vs {@code 234} variants through under
 * concurrency.
 *
 * <p>Pins the 409 shape throughout: {@code PHONE_CONFLICT}/{@code EMAIL_CONFLICT}
 * with {@code conflictingField} and a message stating the value already exists.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberProfileCanonicalUniquenessIT {

    // Redis-backed revocation checks. The real service fails closed when Redis is
    // undeterminable; this context has no Redis, so stub the checks to stay deterministic.
    @MockitoBean
    private TokenRevocationService tokenRevocationService;

    private static final String DRAFT_URL = "/api/v1/members/me/profile/draft";
    private static final String PHOTO_URL = "/api/v1/members/me/profile/photo";
    private static final String SUBMIT_URL = "/api/v1/members/me/profile/submit";

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    private Church churchA;
    private Church churchB;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM member_audit_events");
        jdbcTemplate.execute("DELETE FROM member_verification_status");
        jdbcTemplate.execute("DELETE FROM member_profiles");
        jdbcTemplate.execute("DELETE FROM member_media_assets");
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        churchA = churchRepository.save(Church.builder()
                .name("Canonical Church A " + UUID.randomUUID()).address("1 Canonical Way")
                .status("ACTIVE").churchType("PARENT").build());
        churchB = churchRepository.save(Church.builder()
                .name("Canonical Church B " + UUID.randomUUID()).address("2 Canonical Way")
                .status("ACTIVE").churchType("PARENT").build());
    }

    @Test
    void draftCanonicalPhoneVariantAcrossChurches_returns409PhoneConflict() throws Exception {
        memberRepository.save(Member.builder()
                .tel("+2348031112233").firstName("Owner").lastName("Phone")
                .emailAddress("owner.phone." + UUID.randomUUID() + "@example.test")
                .gender(Gender.MALE).church(churchA).userId(511L).build());
        Member other = memberRepository.save(Member.builder()
                .tel("+2348031112244").firstName("Other").lastName("Phone")
                .emailAddress("other.phone." + UUID.randomUUID() + "@example.test")
                .gender(Gender.FEMALE).church(churchB).userId(512L).build());

        // Same canonical digits, different literal formatting: must still collide.
        String body = """
                {"phone":"234 803-111-2233","idempotencyKey":"draft-phone-%s"}
                """.formatted(UUID.randomUUID());

        mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", "Bearer " + token(other, churchB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("PHONE_CONFLICT"))
                .andExpect(jsonPath("$.conflictingField").value("phone"))
                .andExpect(jsonPath("$.message", containsString("already exists")));
    }

    @Test
    void draftCanonicalEmailVariantAcrossChurches_returns409EmailConflict() throws Exception {
        memberRepository.save(Member.builder()
                .tel("+2348031112255").firstName("Owner").lastName("Email")
                .emailAddress("Grace.Member@example.test")
                .gender(Gender.MALE).church(churchA).userId(513L).build());
        Member other = memberRepository.save(Member.builder()
                .tel("+2348031112266").firstName("Other").lastName("Email")
                .emailAddress("other.email." + UUID.randomUUID() + "@example.test")
                .gender(Gender.FEMALE).church(churchB).userId(514L).build());

        // Same canonical address, different case plus surrounding whitespace.
        String body = """
                {"email":"  GRACE.member@EXAMPLE.test  ","idempotencyKey":"draft-email-%s"}
                """.formatted(UUID.randomUUID());

        mockMvc.perform(put(DRAFT_URL)
                        .header("Authorization", "Bearer " + token(other, churchB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("EMAIL_CONFLICT"))
                .andExpect(jsonPath("$.conflictingField").value("email"))
                .andExpect(jsonPath("$.message", containsString("already exists")));
    }

    @Test
    void databaseRejectsCanonicallyEqualButLiterallyDifferentPhones() {
        memberRepository.saveAndFlush(Member.builder()
                .tel("+2348035556666").firstName("First").lastName("Holder")
                .emailAddress("first.holder." + UUID.randomUUID() + "@example.test")
                .gender(Gender.MALE).church(churchA).userId(515L).build());

        // Same canonical digits ("2348035556666") with different literal
        // formatting: the literal-string unique constraint cannot see this,
        // the canonical unique constraint must.
        assertThatThrownBy(() -> memberRepository.saveAndFlush(Member.builder()
                        .tel("234 803-555-6666").firstName("Second").lastName("Holder")
                        .emailAddress("second.holder." + UUID.randomUUID() + "@example.test")
                        .gender(Gender.FEMALE).church(churchB).userId(516L).build()))
                .as("canonical phone unique constraint rejects formatting variants")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void reusingSoftDeletedPhone_returns409PhoneConflictNotIdempotencyConflict() throws Exception {
        // T117 (FR-117): soft-deleted rows keep their contact uniqueness (the DB
        // canonical uniques cover every row, including deleted ones), so the
        // application pre-check must see them too. Reusing a deleted member's
        // phone is denied with 409 PHONE_CONFLICT naming "phone".
        Member deleted = memberRepository.save(Member.builder()
                .tel("+2348037778888").firstName("Gone").lastName("Holder")
                .emailAddress("gone.holder." + UUID.randomUUID() + "@example.test")
                .gender(Gender.MALE).church(churchA).userId(519L).build());
        deleted.setDeleted(true);
        memberRepository.saveAndFlush(deleted);

        Member heir = memberRepository.save(Member.builder()
                .tel("+2348037778899").firstName("Heir").lastName("Holder")
                .emailAddress("heir.holder." + UUID.randomUUID() + "@example.test")
                .gender(Gender.FEMALE).church(churchB).userId(520L).build());

        try {
            long photoId = uploadPassportPhoto(heir, churchB, "upload-heir-" + UUID.randomUUID());
            String body = submitBody(heir.getEmailAddress(), "234-803-777-8888", photoId,
                    "heir-" + UUID.randomUUID());

            mockMvc.perform(post(SUBMIT_URL)
                            .header("Authorization", "Bearer " + token(heir, churchB))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error").value("PHONE_CONFLICT"))
                    .andExpect(jsonPath("$.conflictingField").value("phone"))
                    .andExpect(jsonPath("$.message", containsString("already exists")));
        } finally {
            // Self-cleaning (T117): the soft-deleted holder is invisible to the
            // @SQLRestriction-filtered deleteAll() in setUp, so a plain
            // repository cleanup would leave it behind and its church row
            // undeletable for every later test. Hard-remove both fixture rows
            // (asset first for the owner FK) via JdbcTemplate.
            jdbcTemplate.update(
                    "DELETE FROM member_media_assets WHERE owner_member_id = ?", heir.getId());
            jdbcTemplate.update("DELETE FROM members WHERE id = ?", heir.getId());
            jdbcTemplate.update("DELETE FROM members WHERE id = ?", deleted.getId());
        }
    }

    @Test
    void concurrentDuplicatePhoneSubmit_serializesToOneWinnerAndOne409() throws Exception {
        Member racerC = memberRepository.save(Member.builder()
                .tel("+2348030005001").firstName("Racer").lastName("Cee")
                .emailAddress("racer.c." + UUID.randomUUID() + "@example.test")
                .gender(Gender.MALE).church(churchA).userId(517L).build());
        Member racerD = memberRepository.save(Member.builder()
                .tel("+2348030005002").firstName("Racer").lastName("Dee")
                .emailAddress("racer.d." + UUID.randomUUID() + "@example.test")
                .gender(Gender.FEMALE).church(churchB).userId(518L).build());

        long photoC = uploadPassportPhoto(racerC, churchA, "upload-c-" + UUID.randomUUID());
        long photoD = uploadPassportPhoto(racerD, churchB, "upload-d-" + UUID.randomUUID());

        // Canonically equal ("2348039998877") but literally different, so the
        // old literal-string unique constraint cannot arbitrate: only the
        // canonical constraint (or the canonical pre-check) may decide.
        String bodyC = submitBody(racerC.getEmailAddress(), "+2348039998877", photoC,
                "race-c-" + UUID.randomUUID());
        String bodyD = submitBody(racerD.getEmailAddress(), "234-803-999-8877", photoD,
                "race-d-" + UUID.randomUUID());

        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<MvcResult> futureC = pool.submit(gatedSubmit(racerC, churchA, bodyC, startGate));
            Future<MvcResult> futureD = pool.submit(gatedSubmit(racerD, churchB, bodyD, startGate));
            startGate.countDown();

            MvcResult resultC = futureC.get(60, TimeUnit.SECONDS);
            MvcResult resultD = futureD.get(60, TimeUnit.SECONDS);

            int statusC = resultC.getResponse().getStatus();
            int statusD = resultD.getResponse().getStatus();
            assertThat(List.of(statusC, statusD))
                    .as("concurrent duplicate submit serializes to exactly one winner")
                    .containsExactlyInAnyOrder(200, 409);

            MvcResult loser = statusC == 409 ? resultC : resultD;
            String loserBody = loser.getResponse().getContentAsString();
            assertThat(loserBody)
                    .as("loser keeps the 409 PHONE_CONFLICT shape")
                    .contains("PHONE_CONFLICT");
            assertThat(loserBody).contains("\"conflictingField\":\"phone\"");
            assertThat(loserBody).contains("already exists");
        } finally {
            pool.shutdownNow();
        }

        assertThat(canonicalPhoneHolderCount("2348039998877"))
                .as("canonical phone is held exactly once after the race")
                .isEqualTo(1);
        assertThat(auditCountFor(racerC.getId()) + auditCountFor(racerD.getId()))
                .as("exactly one first-commit audit row across both racers")
                .isEqualTo(1);
    }

    private Callable<MvcResult> gatedSubmit(Member racer, Church church, String body,
            CountDownLatch startGate) {
        return () -> {
            if (!startGate.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Race start gate timed out");
            }
            return mockMvc.perform(post(SUBMIT_URL)
                            .header("Authorization", "Bearer " + token(racer, church))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andReturn();
        };
    }

    private long uploadPassportPhoto(Member owner, Church church, String uploadKey)
            throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "passport.jpg", "image/jpeg", jpegBytes(20 * 1024));
        MvcResult result = mockMvc.perform(multipart(PHOTO_URL)
                        .file(file)
                        .param("consent", "true")
                        .param("idempotencyKey", uploadKey)
                        .header("Authorization", "Bearer " + token(owner, church)))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.photoId").exists())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll("(?s).*\"photoId\"\\s*:\\s*(\\d+).*", "$1"));
    }

    private String submitBody(String email, String phone, long photoId, String idempotencyKey) {
        return """
                {"displayName":"Racer Member","phone":"%s",
                 "email":"%s","street":"1 Race Way",
                 "city":"Lagos","state":"Lagos","country":"Nigeria","postalCode":"100001",
                 "baptismStatus":"baptized","baptismDate":"2020-05-01","baptismPlace":"Grace Church",
                 "communicantStatus":"communicant","communicantDate":"2021-06-01",
                 "communicantPlace":"Grace Church","photoId":%d,"idempotencyKey":"%s"}
                """.formatted(phone, email, photoId, idempotencyKey);
    }

    private long canonicalPhoneHolderCount(String canonicalPhone) {
        List<Map<String, Object>> rows = new ArrayList<>();
        try {
            rows.addAll(jdbcTemplate.queryForList(
                    "SELECT id FROM members WHERE canonical_tel = ?", canonicalPhone));
        } catch (RuntimeException missingColumn) {
            // Pre-T097 schema has no canonical column: fall back to counting
            // literal holders so the race assertion still demonstrates the bug.
            rows.addAll(jdbcTemplate.queryForList(
                    "SELECT id FROM members WHERE tel IN ('+2348039998877','234-803-999-8877')"));
        }
        return rows.size();
    }

    private long auditCountFor(long memberId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM member_audit_events WHERE subject_member_id = ?",
                Long.class, memberId);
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

    private String token(Member target, Church church) {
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
