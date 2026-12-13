package com.mikkytrionze.churchmanagement.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Tier and profile GET behavior. Each self-read resolves the caller from
 * stored rows only. Unknown or foreign principals fail closed with no data.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class TierProfileGetContractTest {

    private static final String TIER_URL = "/api/v1/members/me/tier";
    private static final String PROFILE_URL = "/api/v1/profile";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void tierInScope_returns200WithTierRecord() throws Exception {
        String member = MemberTierFixtures.bearer(
                jwtUtil, "member-8002", MemberTierFixtures.standardMemberClaims(1L));

        mockMvc.perform(get(TIER_URL).header("Authorization", member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(8002))
                .andExpect(jsonPath("$.churchId").value(1))
                .andExpect(jsonPath("$.tier").value("STANDARD_MEMBER"))
                .andExpect(jsonPath("$.suspended").value(false))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void tierExpiredCredential_failsClosedWithoutData() throws Exception {
        Map<String, Object> claims = MemberTierFixtures.standardMemberClaims(1L);
        claims.put("cred_state", "EXPIRED");
        String expired = MemberTierFixtures.bearer(jwtUtil, "member-8002", claims);

        mockMvc.perform(get(TIER_URL).header("Authorization", expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_ACCOUNT_NOT_ELIGIBLE"))
                .andExpect(jsonPath("$.tier").doesNotExist())
                .andExpect(jsonPath("$.memberId").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void tierForeignPrincipal_failsClosed403WithoutSideEffects() throws Exception {
        String foreign = MemberTierFixtures.bearer(
                jwtUtil, "intruder-9", MemberTierFixtures.standardMemberClaims(2L));
        Long before = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM members", Long.class);

        mockMvc.perform(get(TIER_URL).header("Authorization", foreign))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.tier").doesNotExist())
                .andExpect(jsonPath("$.memberId").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));

        // The read path writes nothing: the stored row count is unchanged.
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM members", Long.class))
                .isEqualTo(before);
    }

    @Test
    void profileInScope_returns200WithProfileRecord() throws Exception {
        String member = MemberTierFixtures.bearer(
                jwtUtil, "member-8002", MemberTierFixtures.standardMemberClaims(1L));

        mockMvc.perform(get(PROFILE_URL).header("Authorization", member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Tier"))
                .andExpect(jsonPath("$.lastName").value("Seed"))
                .andExpect(jsonPath("$.phoneNumber").value("+2347008002"))
                .andExpect(jsonPath("$.username").value("+2347008002"))
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void profileUnknownUser_returns404WithExactCodeAndNoData() throws Exception {
        String ghost = MemberTierFixtures.bearer(
                jwtUtil, "ghost-nobody", MemberTierFixtures.standardMemberClaims(1L));

        mockMvc.perform(get(PROFILE_URL).header("Authorization", ghost))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.firstName").doesNotExist())
                .andExpect(jsonPath("$.phoneNumber").doesNotExist())
                .andExpect(jsonPath("$.username").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void profileForeignPrincipal_failsClosedWithoutDataOrSideEffects() throws Exception {
        String foreign = MemberTierFixtures.bearer(
                jwtUtil, "intruder-9", MemberTierFixtures.standardMemberClaims(2L));
        Long before = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM members", Long.class);

        mockMvc.perform(get(PROFILE_URL).header("Authorization", foreign))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.firstName").doesNotExist())
                .andExpect(jsonPath("$.phoneNumber").doesNotExist())
                .andExpect(jsonPath("$.username").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));

        // The read path writes nothing: the stored row count is unchanged.
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM members", Long.class))
                .isEqualTo(before);
    }
}
