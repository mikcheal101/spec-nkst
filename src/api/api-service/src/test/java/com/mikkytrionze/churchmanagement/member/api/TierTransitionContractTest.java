package com.mikkytrionze.churchmanagement.member.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
 * T054 contract: a version mismatch on suspend, downgrade, or revoke returns
 * 409 with code TIER_VERSION_CONFLICT. Fails until control edges land.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class TierTransitionContractTest {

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
    void suspend_withStaleVersion_returns409TierVersionConflict() throws Exception {
        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                4001L, 1L, "SUSPEND", 0L,
                                "{\"reason\":\"Policy violation\"}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIER_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.message").value("Tier version conflict; re-read and retry"))
                .andExpect(jsonPath("$.afterTier").doesNotExist());
    }

    @Test
    void downgrade_withStaleVersion_returns409TierVersionConflict() throws Exception {
        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                4002L, 1L, "DOWNGRADE", 0L,
                                "{\"reason\":\"Evidence lapsed\"}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIER_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.message").value("Tier version conflict; re-read and retry"))
                .andExpect(jsonPath("$.afterTier").doesNotExist());
    }

    @Test
    void revoke_withStaleVersion_returns409TierVersionConflict() throws Exception {
        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", adminBearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                4003L, 1L, "REVOKE", 0L,
                                "{\"reason\":\"Account closed\"}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIER_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.message").value("Tier version conflict; re-read and retry"))
                .andExpect(jsonPath("$.afterTier").doesNotExist());
    }

    private String adminBearer() {
        return MemberTierFixtures.bearer(
                jwtUtil, "admin-control", MemberTierFixtures.adminClaims(1L));
    }
}
