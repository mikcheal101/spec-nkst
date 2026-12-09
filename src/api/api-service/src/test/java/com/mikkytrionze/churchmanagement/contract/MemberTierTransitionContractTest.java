package com.mikkytrionze.churchmanagement.contract;

import static org.assertj.core.api.Assertions.assertThat;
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
 * T042 contract: approval to Verified Communicant requires approved baptism
 * and communicant evidence plus a matching expectedVersion. Fails until the
 * communicant evidence validator and approval service land.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberTierTransitionContractTest {

    private static final String TRANSITIONS_URL = "/api/v1/members/tier/transitions";

    private static final String FULL_EVIDENCE =
            "{\"baptism\":{\"status\":\"APPROVED\"},\"communicant\":{\"status\":\"APPROVED\"}}";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void approve_withoutBaptismEvidence_isRejectedFailClosed() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                2001L, 1L, "APPROVE_TO_VERIFIED", 1L,
                                "{\"communicant\":{\"status\":\"APPROVED\"}}")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"));

        assertThat(ledgerRowsForCorrelation("no-baptism-never-sent")).isZero();
    }

    @Test
    void approve_withoutCommunicantEvidence_isRejectedFailClosed() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                2002L, 1L, "APPROVE_TO_VERIFIED", 1L,
                                "{\"baptism\":{\"status\":\"APPROVED\"}}")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"));
    }

    @Test
    void approve_withFullEvidence_movesStandardToVerified() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));
        String correlationId = MemberTierFixtures.correlationId();

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", clerk)
                        .header("X-Correlation-ID", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                2003L, 1L, "APPROVE_TO_VERIFIED", 1L, FULL_EVIDENCE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.beforeTier").value("STANDARD_MEMBER"))
                .andExpect(jsonPath("$.afterTier").value("VERIFIED_COMMUNICANT"))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.correlationId").value(correlationId));
    }

    @Test
    void approve_withStaleExpectedVersion_returns409TierVersionConflict() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                2004L, 1L, "APPROVE_TO_VERIFIED", 0L, FULL_EVIDENCE)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIER_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.message").value("Tier version conflict; re-read and retry"));
    }

    private long ledgerRowsForCorrelation(String correlationId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE correlation_id = ?", Long.class, correlationId);
        return count == null ? 0 : count;
    }
}
