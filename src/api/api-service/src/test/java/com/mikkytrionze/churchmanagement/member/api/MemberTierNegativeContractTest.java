package com.mikkytrionze.churchmanagement.member.api;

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
 * T051 negative tests: self-approval fails closed, cross-church clerk fails,
 * and incomplete evidence keeps STANDARD_MEMBER. Fails until approval lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberTierNegativeContractTest {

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
    void selfApproval_isRejectedFailClosed() throws Exception {
        // T092: clerk authority with a same-church target, correct version, and
        // full evidence, so the only denial point is the server-side self
        // check (assertNotSelf on member 3001), not a role denial.
        String clerkSelf = MemberTierFixtures.bearer(
                jwtUtil, "clerk-self", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", clerkSelf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                3001L, 1L, "APPROVE_TO_VERIFIED", 1L, FULL_EVIDENCE)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.details").doesNotExist())
                .andExpect(header().exists("X-Correlation-ID"));
    }

    @Test
    void crossChurchClerk_isRejectedWithNoDisclosure() throws Exception {
        String clerkOfChurchB = MemberTierFixtures.bearer(
                jwtUtil, "clerk-b", MemberTierFixtures.clerkClaims(2L));

        String body = mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", clerkOfChurchB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                3002L, 1L, "APPROVE_TO_VERIFIED", 1L, FULL_EVIDENCE)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(body).doesNotContain("3002");
    }

    @Test
    void incompleteEvidence_keepsStandardMember() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(post(TRANSITIONS_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MemberTierFixtures.transitionBody(
                                3003L, 1L, "APPROVE_TO_VERIFIED", 1L,
                                "{\"baptism\":{\"status\":\"PENDING\"},"
                                        + "\"communicant\":{\"status\":\"APPROVED\"}}")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.afterTier").doesNotExist());
    }
}
