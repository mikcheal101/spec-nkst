package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T008: queue scope isolation for {@code GET /api/v1/churches/{churchId}/verifications}.
 *
 * <p>Covers spec.md FR-001 (queue scoped to the clerk church), FR-005 (scope
 * enforced in the data query before pagination), FR-014 (cross-church and
 * unauthenticated reads fail closed with no data leak) and SC-002 (zero
 * cross-church records visible during acceptance). The contract
 * ({@code verification-review.openapi.yaml}) defines 200/400/401/403 only:
 * the queue never answers 429.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t008"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewContractTest {

    private static final String QUEUE_URL = "/api/v1/churches/1/verifications";
    private static final String FOREIGN_QUEUE_URL = "/api/v1/churches/2/verifications";
    private static final String FOREIGN_SUBMISSION_URL =
            "/api/v1/churches/2/verifications/sub_church_b_001";

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void queueAsChurchClerkReturnsOnlyOwnChurchRowsWithScopedTotals() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        String body = mockMvc.perform(get(QUEUE_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[*].churchId", everyItem(is("1"))))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").isNumber())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("\"churchId\":2");
        assertThat(body).doesNotContain("\"churchId\":\"2\"");
        assertThat(body).doesNotContain("ch_B");
    }

    @Test
    void crossChurchQueueReadDeniedFailClosedWithZeroLeak() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        String body = mockMvc.perform(get(FOREIGN_QUEUE_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andExpect(jsonPath("$.items").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("ch_B");
        assertThat(body).doesNotContain("\"items\"");
    }

    @Test
    void crossChurchDirectSubmissionReadDeniedWithZeroLeak() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        String body = mockMvc.perform(get(FOREIGN_SUBMISSION_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Access denied"))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("sub_church_b_001");
    }

    @Test
    void unauthenticatedQueueReadDeniedWithZeroLeak() throws Exception {
        String body = mockMvc.perform(get(QUEUE_URL)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"))
                .andExpect(jsonPath("$.items").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("\"items\"");
    }

    @Test
    void queueReadsNeverReturn429() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        for (int i = 0; i < 5; i++) {
            int queueStatus = mockMvc.perform(get(QUEUE_URL)
                            .header("Authorization", clerk)
                            .contentType(MediaType.APPLICATION_JSON))
                    .andReturn().getResponse().getStatus();

            assertThat(queueStatus)
                    .as("queue read %d must never be throttled (contract defines no 429)", i)
                    .isNotEqualTo(429);
            assertThat(queueStatus).isEqualTo(200);
        }
    }
}
