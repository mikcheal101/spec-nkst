package com.mikkytrionze.churchmanagement.member.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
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
 * T065 stale-token regression: reuse of a token minted before a downgrade
 * never grants excess privilege. Fails until server-side tier re-check lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class StaleTierTokenRegressionTest {

    private static final String TRANSITIONS_URL = "/api/v1/members/tier/transitions";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void staleVerifiedToken_afterDowngrade_deniesCommunicantOnly() throws Exception {
        String staleVerified = MemberTierFixtures.bearer(
                jwtUtil, "member-5001", MemberTierFixtures.verifiedCommunicantClaims(1L));
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-dg", MemberTierFixtures.adminClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                5001L, 1L, "DOWNGRADE", 2L,
                                "{\"reason\":\"Evidence lapsed\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.afterTier").value("STANDARD_MEMBER"));

        mockMvc.perform(get("/api/v1/announcements/a-communicant-1")
                        .header("Authorization", staleVerified))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void tierRead_withStaleToken_reflectsCurrentTier() throws Exception {
        String staleVerified = MemberTierFixtures.bearer(
                jwtUtil, "member-5002", MemberTierFixtures.verifiedCommunicantClaims(1L));
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-dg", MemberTierFixtures.adminClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                5002L, 1L, "DOWNGRADE", 2L,
                                "{\"reason\":\"Evidence lapsed\"}")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/members/me/tier")
                        .header("Authorization", staleVerified))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("STANDARD_MEMBER"))
                .andExpect(jsonPath("$.suspended").value(false));
    }

    @Test
    void suspendedMember_withPreSuspensionToken_keepsGuestLevelOnly() throws Exception {
        String preSuspension = MemberTierFixtures.bearer(
                jwtUtil, "member-5003", MemberTierFixtures.verifiedCommunicantClaims(1L));
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-sp", MemberTierFixtures.adminClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                5003L, 1L, "SUSPEND", 2L,
                                "{\"reason\":\"Policy violation\"}")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.afterTier").value("VERIFIED_COMMUNICANT"));

        mockMvc.perform(get("/api/v1/contributions/c-9")
                        .header("Authorization", preSuspension))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"));
    }
}
