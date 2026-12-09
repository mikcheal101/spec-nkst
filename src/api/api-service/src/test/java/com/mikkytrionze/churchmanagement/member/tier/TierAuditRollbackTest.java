package com.mikkytrionze.churchmanagement.member.tier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T076 rollback: a rejected write records zero new ledger rows and keeps the
 * stored tier and version. Fails until transactional audit coupling lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class TierAuditRollbackTest {

    private static final String TRANSITIONS_URL = "/api/v1/members/tier/transitions";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void versionConflict_writesZeroNewLedgerRows() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-rb", MemberTierFixtures.adminClaims(1L));
        String correlationId = "rollback-" + UUID.randomUUID();

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .header("X-Correlation-ID", correlationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                8001L, 1L, "DOWNGRADE", 0L,
                                "{\"reason\":\"Evidence lapsed\"}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIER_VERSION_CONFLICT"));

        assertThat(auditLogRepository.search(
                        null, null, null, "MEMBER_TIER", correlationId, PageRequest.of(0, 10))
                        .getTotalElements())
                .as("rejected write records zero new ledger rows")
                .isZero();
    }

    @Test
    void versionConflict_keepsStoredTierAndVersion() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-rb", MemberTierFixtures.adminClaims(1L));
        String member = MemberTierFixtures.bearer(
                jwtUtil, "member-8002", MemberTierFixtures.standardMemberClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                8002L, 1L, "SUSPEND", 0L,
                                "{\"reason\":\"Policy violation\"}")))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/members/me/tier").header("Authorization", member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("STANDARD_MEMBER"))
                .andExpect(jsonPath("$.version").value(1));
    }
}
