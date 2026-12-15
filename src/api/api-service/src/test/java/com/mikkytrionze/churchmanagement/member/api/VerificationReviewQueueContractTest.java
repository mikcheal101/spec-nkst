package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
import org.springframework.test.web.servlet.MvcResult;

/**
 * T009: queue filter and paging contract for {@code GET /api/v1/churches/{churchId}/verifications}.
 *
 * <p>Covers spec.md FR-001 (queue scoped to the clerk church), FR-003 (state and
 * date filters) and FR-004 (page contents and totals reflect only the scoped
 * set, size at most 100). The contract ({@code verification-review.openapi.yaml})
 * defines {@code state/from/to/page/size} with {@code items/page/size/total}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=026-t009"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class VerificationReviewQueueContractTest {

    private static final String QUEUE_URL = "/api/v1/churches/1/verifications";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @MockitoBean TokenRevocationService tokenRevocationService;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void stateFilterReturnsOnlyMatchingRows() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        for (String state : List.of("pending_verification", "verified", "rejected")) {
            mockMvc.perform(get(QUEUE_URL)
                            .param("state", state)
                            .param("size", "50")
                            .header("Authorization", clerk)
                            .contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items").isArray())
                    .andExpect(jsonPath("$.page").value(1))
                    .andExpect(jsonPath("$.size").value(50))
                    .andExpect(jsonPath("$.total").isNumber())
                    .andExpect(jsonPath("$.items[*].state", everyItem(is(state))));
        }
    }

    @Test
    void unknownStateIsRejected() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        String body = mockMvc.perform(get(QUEUE_URL)
                        .param("state", "not_a_state")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.items").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("\"items\"");
    }

    @Test
    void dateWindowFiltersSubmissions() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        MvcResult wide = mockMvc.perform(get(QUEUE_URL)
                        .param("from", "2000-01-01T00:00:00Z")
                        .param("to", "2100-01-01T00:00:00Z")
                        .param("size", "100")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.total").isNumber())
                .andReturn();

        MvcResult unfiltered = mockMvc.perform(get(QUEUE_URL)
                        .param("size", "100")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").isNumber())
                .andReturn();

        int wideTotal = MAPPER.readTree(wide.getResponse().getContentAsString()).get("total").asInt();
        int fullTotal = MAPPER.readTree(unfiltered.getResponse().getContentAsString()).get("total").asInt();
        assertThat(wideTotal).isEqualTo(fullTotal);

        MvcResult future = mockMvc.perform(get(QUEUE_URL)
                        .param("from", "2099-01-01T00:00:00Z")
                        .param("to", "2099-12-31T23:59:59Z")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.total").value(0))
                .andReturn();

        assertThat(future.getResponse().getContentAsString()).doesNotContain("ch_B");
    }

    @Test
    void pageAndSizeAreRespected() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(get(QUEUE_URL)
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20));

        MvcResult first = mockMvc.perform(get(QUEUE_URL)
                        .param("page", "1")
                        .param("size", "1")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.total").isNumber())
                .andReturn();

        int total = MAPPER.readTree(first.getResponse().getContentAsString()).get("total").asInt();
        JsonNode firstItems = MAPPER.readTree(first.getResponse().getContentAsString()).get("items");
        assertThat(firstItems.size()).isLessThanOrEqualTo(1);
        assertThat(total).isGreaterThanOrEqualTo(firstItems.size());

        MvcResult second = mockMvc.perform(get(QUEUE_URL)
                        .param("page", "2")
                        .param("size", "1")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.total").value(total))
                .andReturn();

        if (total > 1) {
            String firstId = MAPPER.readTree(first.getResponse().getContentAsString())
                    .get("items").get(0).get("id").asText();
            String secondId = MAPPER.readTree(second.getResponse().getContentAsString())
                    .get("items").get(0).get("id").asText();
            assertThat(secondId).isNotEqualTo(firstId);
        }
    }

    @Test
    void sizeAboveMaxIsRejected() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        mockMvc.perform(get(QUEUE_URL)
                        .param("size", "100")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100));

        String body = mockMvc.perform(get(QUEUE_URL)
                        .param("size", "101")
                        .header("Authorization", clerk)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.items").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("\"items\"");
    }

    @Test
    void totalsReflectScopedChurchASetOnlyAcrossPages() throws Exception {
        String clerk = MemberTierFixtures.bearer(
                jwtUtil, "clerk-a", MemberTierFixtures.clerkClaims(1L));

        int pageSize = 2;
        int page = 1;
        int total = -1;
        List<String> ids = new ArrayList<>();

        while (true) {
            MvcResult result = mockMvc.perform(get(QUEUE_URL)
                            .param("page", String.valueOf(page))
                            .param("size", String.valueOf(pageSize))
                            .header("Authorization", clerk)
                            .contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items").isArray())
                    .andExpect(jsonPath("$.page").value(page))
                    .andExpect(jsonPath("$.total").isNumber())
                    .andExpect(jsonPath("$.items[*].churchId", everyItem(is("1"))))
                    .andReturn();

            JsonNode root = MAPPER.readTree(result.getResponse().getContentAsString());
            if (total < 0) {
                total = root.get("total").asInt();
            } else {
                assertThat(root.get("total").asInt())
                        .as("total must stay scoped across pages (page %d)", page)
                        .isEqualTo(total);
            }
            JsonNode items = root.get("items");
            for (JsonNode item : items) {
                ids.add(item.get("id").asText());
            }
            assertThat(result.getResponse().getContentAsString()).doesNotContain("ch_B");
            if (items.size() < pageSize || ids.size() >= total) {
                break;
            }
            page++;
            assertThat(page).as("queue must terminate within scoped pages").isLessThan(50);
        }

        assertThat(ids).hasSize(total);
        Set<String> unique = new HashSet<>(ids);
        assertThat(unique).hasSameSizeAs(ids);
    }
}
