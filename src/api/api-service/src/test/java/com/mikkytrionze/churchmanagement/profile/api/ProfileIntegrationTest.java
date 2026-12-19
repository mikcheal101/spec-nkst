package com.mikkytrionze.churchmanagement.profile.api;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class ProfileIntegrationTest {

    // Redis-backed revocation checks. The real service fails closed when Redis is
    // undeterminable; this context has no Redis, so stub the checks to stay deterministic.
    @MockitoBean
    private TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired MemberRepository memberRepository;
    @Autowired ChurchRepository churchRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    Church church;
    Member member;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        church = churchRepository.save(Church.builder().name("C1").address("A").status("ACTIVE").churchType("PARENT").build());
        member = memberRepository.save(Member.builder()
                .id(null).tel("1234567890").firstName("John").lastName("Doe").middleName("M")
                .emailAddress("john@test.com").gender(Gender.MALE).church(church).userId(100L).build());
    }

    String token(Member m) {
        String jti = "jti-" + UUID.randomUUID();
        // SecurityUtils resolves current user by identifier (tel/email) from Authentication.getName().
        Map<String, Object> claims = new java.util.HashMap<>();
        claims.put("uid", m.getUserId());
        claims.put("churchId", church.getId());
        claims.put("perm_epoch", 0L);
        claims.put("jti", jti);
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", List.of("PROFILE:READ", "PROFILE:UPDATE"));
        return jwtUtil.generateToken(m.getTel(), 3600_000L, "access", claims);
    }

    @Test
    void getProfile_returnsCurrentUserProfile() throws Exception {
        mockMvc.perform(get("/api/v1/profile").header("Authorization", "Bearer " + token(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("John"))
                .andExpect(jsonPath("$.email").value("john@test.com"))
                .andExpect(jsonPath("$.phoneNumber").value("1234567890"))
                .andExpect(jsonPath("$.username").value("1234567890"));
    }

    @Test
    void updateProfile_persistsPartialSafeAndReturnsLatest() throws Exception {
        String body = "{\"firstName\":\"Jane\",\"lastName\":\"Doe\",\"tel\":\"1234567890\",\"emailAddress\":\"john@test.com\"}";
        mockMvc.perform(post("/api/v1/profile").header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Jane"))
                .andExpect(jsonPath("$.middleName").value("M"))
                .andExpect(jsonPath("$.email").value("john@test.com"));

        Member reloaded = memberRepository.findById(member.getId()).orElseThrow();
        assertThat(reloaded.getFirstName()).isEqualTo("Jane");
        assertThat(reloaded.getMiddleName()).isEqualTo("M"); // no clobber
    }

    @Test
    void updateProfile_duplicateContact_returnsExact409NoPersistence() throws Exception {
        // T118 (FR-121): canonical pre-check with the exact PHONE_CONFLICT signal.
        memberRepository.save(Member.builder().tel("9999999999").firstName("Other").lastName("User")
                .emailAddress("other@test.com").gender(Gender.MALE).church(church).userId(101L).build());

        String body = "{\"firstName\":\"Jane\",\"lastName\":\"Doe\",\"tel\":\"9999999999\",\"emailAddress\":\"john@test.com\"}";
        mockMvc.perform(post("/api/v1/profile").header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PHONE_CONFLICT"))
                .andExpect(jsonPath("$.message").value("phone already exists"))
                .andExpect(jsonPath("$.details.conflictingField").value("phone"));

        Member reloaded = memberRepository.findById(member.getId()).orElseThrow();
        assertThat(reloaded.getTel()).isEqualTo("1234567890");
    }

    @Test
    void updateProfile_canonicalFormatDuplicate_returnsPhoneConflict() throws Exception {
        // T118 (FR-121): formatting variants collapse to the same canonical digits.
        memberRepository.save(Member.builder().tel("2348031234567").firstName("Other").lastName("User")
                .emailAddress("other@test.com").gender(Gender.MALE).church(church).userId(102L).build());

        String body = "{\"firstName\":\"Jane\",\"lastName\":\"Doe\",\"tel\":\"+234 803-123-4567\",\"emailAddress\":\"john@test.com\"}";
        mockMvc.perform(post("/api/v1/profile").header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PHONE_CONFLICT"))
                .andExpect(jsonPath("$.message").value("phone already exists"));

        Member reloaded = memberRepository.findById(member.getId()).orElseThrow();
        assertThat(reloaded.getTel()).isEqualTo("1234567890");
    }

    @Test
    void updateProfile_caseVariantEmailDuplicate_returnsEmailConflict() throws Exception {
        // T118 (FR-121): emails compare trim plus lower-case.
        memberRepository.save(Member.builder().tel("0800000001").firstName("Other").lastName("User")
                .emailAddress("taken@test.com").gender(Gender.MALE).church(church).userId(103L).build());

        String body = "{\"firstName\":\"Jane\",\"lastName\":\"Doe\",\"tel\":\"1234567890\",\"emailAddress\":\"TAKEN@test.com\"}";
        mockMvc.perform(post("/api/v1/profile").header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_CONFLICT"))
                .andExpect(jsonPath("$.message").value("email already exists"))
                .andExpect(jsonPath("$.details.conflictingField").value("email"));

        Member reloaded = memberRepository.findById(member.getId()).orElseThrow();
        assertThat(reloaded.getEmailAddress()).isEqualTo("john@test.com");
    }

    @Test
    void updateProfile_deletedHeldPhone_returnsExactPhoneConflictNoPersistence() throws Exception {
        // T135 (FR-121): a phone held by a soft-deleted row is denied with the
        // exact PHONE_CONFLICT signal from the deleted-inclusive pre-check
        // (deleted contacts never free), with no state change.
        Member holder = memberRepository.save(Member.builder().tel("0999999979")
                .firstName("Gone").lastName("Holder")
                .emailAddress("gone.holder.019@example.test").gender(Gender.MALE)
                .church(church).userId(197L).build());
        holder.setDeleted(true);
        memberRepository.saveAndFlush(holder);
        try {
            String body = "{\"firstName\":\"Jane\",\"lastName\":\"Doe\",\"tel\":\"0999999979\",\"emailAddress\":\"john@test.com\"}";
            mockMvc.perform(post("/api/v1/profile").header("Authorization", "Bearer " + token(member))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("PHONE_CONFLICT"))
                    .andExpect(jsonPath("$.message").value("phone already exists"));

            Member reloaded = memberRepository.findById(member.getId()).orElseThrow();
            assertThat(reloaded.getTel()).isEqualTo("1234567890");
        } finally {
            // Self-cleaning: the soft-deleted holder is invisible to the
            // @SQLRestriction-filtered deleteAll() in setUp, so a plain
            // repository cleanup would leave it behind and break later church
            // deletes (FK). Hard-remove the fixture row via JdbcTemplate.
            jdbcTemplate.update("DELETE FROM members WHERE id = ?", holder.getId());
        }
    }

    @Test
    void updateProfile_invalidPhone_returns400() throws Exception {
        String body = "{\"firstName\":\"Jane\",\"lastName\":\"Doe\",\"tel\":\"12\",\"emailAddress\":\"john@test.com\"}";
        mockMvc.perform(post("/api/v1/profile").header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void updateProfile_lastSaveWinsSequentialRequests() throws Exception {
        String body1 = "{\"firstName\":\"Jane\",\"lastName\":\"Doe\",\"tel\":\"1234567890\",\"emailAddress\":\"jane1@test.com\"}";
        String body2 = "{\"firstName\":\"Janet\",\"lastName\":\"Doe\",\"tel\":\"1234567890\",\"emailAddress\":\"jane2@test.com\"}";

        mockMvc.perform(post("/api/v1/profile").header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON).content(body1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Jane"));

        mockMvc.perform(post("/api/v1/profile").header("Authorization", "Bearer " + token(member))
                        .contentType(MediaType.APPLICATION_JSON).content(body2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Janet"))
                .andExpect(jsonPath("$.email").value("jane2@test.com"));

        Member reloaded = memberRepository.findById(member.getId()).orElseThrow();
        assertThat(reloaded.getFirstName()).isEqualTo("Janet");
        assertThat(reloaded.getEmailAddress()).isEqualTo("jane2@test.com");
    }
}
