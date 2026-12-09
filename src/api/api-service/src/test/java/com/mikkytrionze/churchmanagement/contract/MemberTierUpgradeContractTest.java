package com.mikkytrionze.churchmanagement.contract;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T028 contract: upgrade from Guest to Standard Member requires
 * {@code onboardingComplete: true}. Fails until the transition service lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberTierUpgradeContractTest {

    private static final String TRANSITIONS_URL = "/api/v1/members/tier/transitions";

    @MockitoBean TokenRevocationService tokenRevocationService;
    @MockitoBean MemberProfileRepository profileRepository;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    /** Complete server-side profile for one upgrade target. */
    private static MemberProfile completeProfile(long memberId) {
        MemberProfile profile = new MemberProfile();
        profile.setMemberId(memberId);
        profile.setCompletionFlag(true);
        return profile;
    }

    @Test
    void upgrade_withIncompleteOnboarding_isRejectedAndKeepsGuest() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-upgrade", MemberTierFixtures.adminClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .header("X-Correlation-ID", MemberTierFixtures.correlationId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                1001L, 1L, "UPGRADE_TO_STANDARD", 0L,
                                "{\"onboardingComplete\":false}")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.details").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void upgrade_withCompleteOnboarding_movesGuestToStandard() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-upgrade", MemberTierFixtures.adminClaims(1L));
        String correlationId = MemberTierFixtures.correlationId();
        // Server flag is authoritative; evidence alone never passes.
        when(profileRepository.findByMemberId(1002L)).thenReturn(Optional.of(completeProfile(1002L)));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .header("X-Correlation-ID", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                1002L, 1L, "UPGRADE_TO_STANDARD", 0L,
                                "{\"onboardingComplete\":true}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value("1002"))
                .andExpect(jsonPath("$.churchId").value("1"))
                .andExpect(jsonPath("$.beforeTier").value("GUEST"))
                .andExpect(jsonPath("$.afterTier").value("STANDARD_MEMBER"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.correlationId").value(correlationId))
                .andExpect(header().string("X-Correlation-ID", correlationId));
    }

    @Test
    void upgrade_withStaleExpectedVersion_returns409TierVersionConflict() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-upgrade", MemberTierFixtures.adminClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                1003L, 1L, "UPGRADE_TO_STANDARD", 99L,
                                "{\"onboardingComplete\":true}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIER_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.message").value("Tier version conflict; re-read and retry"));
    }

    @Test
    void upgrade_correlationId_echoesInBodyAndHeader() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-upgrade", MemberTierFixtures.adminClaims(1L));
        String correlationId = "9f3a2c1e-0000-4000-8000-" + UUID.randomUUID().toString().substring(24);
        // Server flag is authoritative; evidence alone never passes.
        when(profileRepository.findByMemberId(1004L)).thenReturn(Optional.of(completeProfile(1004L)));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .header("X-Correlation-ID", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                1004L, 1L, "UPGRADE_TO_STANDARD", 0L,
                                "{\"onboardingComplete\":true}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correlationId").value(correlationId))
                .andExpect(header().string("X-Correlation-ID", correlationId));
    }
}
