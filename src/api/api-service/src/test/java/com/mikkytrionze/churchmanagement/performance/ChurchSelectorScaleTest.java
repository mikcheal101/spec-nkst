package com.mikkytrionze.churchmanagement.performance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.ChurchManagementApplication;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T141 / SC-001 + SC-002 - the authorized church selector at the declared 25-church scale.
 *
 * <p>The fixture has a nested parent hierarchy (root -> 4 regions -> 20 leaves). The caller is a
 * non-super-admin scoped to the root, so every assertion also proves the selector is driven by the
 * authorization-expanded scope rather than a global, uncapped query.</p>
 */
@SpringBootTest(classes = ChurchManagementApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        // Keep background dispatchers out of the latency samples.
        "search.outbox.poll-ms=3600000",
        "church-admin.outbox.dispatch-delay-ms=3600000",
        "members.outbox.dispatch-delay-ms=3600000",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import({TestCacheConfig.class, ChurchSelectorScaleTest.RedisStubConfig.class})
@Sql(scripts = {"/fixtures/churches-25-cleanup.sql", "/fixtures/churches-25.sql"})
class ChurchSelectorScaleTest {

    private static final long ROOT_CHURCH_ID = 1001L;
    private static final long FIRST_FIXTURE_ID = 1001L;
    private static final long LAST_FIXTURE_ID = 1025L;
    private static final int FIXTURE_SIZE = 25;
    private static final long P95_BUDGET_MS = 500L;

    @TestConfiguration
    static class RedisStubConfig {
        @Bean
        @Primary
        RedisConnectionFactory redisConnectionFactory() {
            return mock(RedisConnectionFactory.class);
        }

        static final ConcurrentHashMap<String, String> store = new ConcurrentHashMap<>();

        @Bean
        @Primary
        StringRedisTemplate stringRedisTemplate() {
            StringRedisTemplate template = mock(StringRedisTemplate.class);
            @SuppressWarnings("unchecked")
            ValueOperations<String, String> ops = mock(ValueOperations.class);
            when(template.opsForValue()).thenReturn(ops);
            when(ops.get(anyString())).thenAnswer(invocation -> store.get(invocation.getArgument(0)));
            doAnswer(invocation -> {
                store.put(invocation.getArgument(0), invocation.getArgument(1));
                return null;
            }).when(ops).set(anyString(), anyString());
            when(template.hasKey(anyString())).thenAnswer(invocation -> store.containsKey(invocation.getArgument(0)));
            when(template.delete(anyString())).thenAnswer(invocation -> store.remove((String) invocation.getArgument(0)) != null);
            return template;
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private ChurchRepository churchRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private UserChurchScopeRepository scopeRepository;
    @MockitoBean
    private MemberEventPublisher memberEventPublisher;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private String token;

    @BeforeEach
    void authorizeScopedAdministrator() {
        RedisStubConfig.store.clear();
        long userId = 700L;
        Church root = churchRepository.findById(ROOT_CHURCH_ID).orElseThrow();
        memberRepository.save(Member.builder()
                .tel("scale-user")
                .firstName("Scale")
                .lastName("Admin")
                .gender(Gender.MALE)
                .emailAddress("scale-user@scale.test")
                .church(root)
                .userId(userId)
                .isBaptised(false)
                .build());
        scopeRepository.save(UserChurchScope.builder().userId(userId).church(root).build());
        Map<String, Object> claims = new java.util.HashMap<>();
        claims.put("uid", userId);
        claims.put("churchId", ROOT_CHURCH_ID);
        claims.put("perm_epoch", 0L);
        claims.put("jti", "jti-" + UUID.randomUUID());
        // Canonical security-state claims: an ACTIVE account with no outstanding gates.
        claims.put("must_change_password", false);
        claims.put("onboarding_required", false);
        claims.put("onboarding_missing", List.of());
        claims.put("cred_state", "ACTIVE");
        claims.put("cred_epoch", 0L);
        claims.put("sec_state_v", 1);
        claims.put("authorities", List.of("CHURCH:VIEW", "CHURCH:READ"));
        token = jwtUtil.generateToken("scale-user", 3600_000L, "access", claims);
    }

    @Test
    void pagesEveryAuthorizedChurchWithSize20AndNeverCapsTheTotal() throws Exception {
        JsonNode firstPage = list(0, 20, "scale");
        assertEquals(FIXTURE_SIZE, firstPage.path("page").path("totalElements").asInt(), "totalElements must be uncapped");
        assertEquals(2, firstPage.path("page").path("totalPages").asInt());
        assertEquals(20, firstPage.path("content").size());

        JsonNode lastPage = list(1, 20, "scale");
        assertEquals(FIXTURE_SIZE, lastPage.path("page").path("totalElements").asInt());
        assertEquals(2, lastPage.path("page").path("totalPages").asInt());
        assertEquals(5, lastPage.path("content").size(), "offset 20 must reach the final five churches");

        Set<Long> reachable = new LinkedHashSet<>();
        firstPage.path("content").forEach(node -> reachable.add(node.path("id").asLong()));
        lastPage.path("content").forEach(node -> reachable.add(node.path("id").asLong()));

        Set<Long> expected = new LinkedHashSet<>();
        for (long id = FIRST_FIXTURE_ID; id <= LAST_FIXTURE_ID; id++) {
            expected.add(id);
        }
        assertEquals(25, reachable.size(), "no duplicates across pages");
        assertEquals(expected, reachable, "every fixture church is reachable by paging");
        assertEquals("SCALE CENTRAL CHAPEL", firstPage.path("content").get(0).path("name").asText());
        Set<String> lastNameSet = new LinkedHashSet<>();
        lastPage.path("content").forEach(node -> lastNameSet.add(node.path("name").asText()));
        assertTrue(lastNameSet.contains("SCALE REGION FOUR"),
                "the final page must include the last alphabetical region");
    }

    @Test
    void totalElementsAndPageCountStayUncappedAcrossEveryPage() throws Exception {
        Set<Long> reachable = new LinkedHashSet<>();
        for (int page = 0; page < 5; page++) {
            JsonNode body = list(page, 5, "scale");
            assertEquals(FIXTURE_SIZE, body.path("page").path("totalElements").asInt(), "page " + page + " total");
            assertEquals(5, body.path("page").path("totalPages").asInt(), "page " + page + " count");
            assertEquals(5, body.path("content").size(), "page " + page + " size");
            body.path("content").forEach(node -> reachable.add(node.path("id").asLong()));
        }
        assertEquals(FIXTURE_SIZE, reachable.size());
    }

    @Test
    void searchMatchesNameAddressParentNameAndEmailInsideTheAuthorizedScope() throws Exception {
        assertEquals(FIXTURE_SIZE, list(0, 20, "scale").path("page").path("totalElements").asInt());

        JsonNode byAddress = list(0, 20, "harbour view");
        assertEquals(1, byAddress.path("page").path("totalElements").asInt());
        assertEquals(1007L, byAddress.path("content").get(0).path("id").asLong());

        JsonNode byParentName = list(0, 20, "region three");
        assertEquals(6, byParentName.path("page").path("totalElements").asInt(), "region parent plus its five leaves");
        Set<Long> parentMatches = new LinkedHashSet<>();
        byParentName.path("content").forEach(node -> parentMatches.add(node.path("id").asLong()));
        assertEquals(Set.of(1004L, 1016L, 1017L, 1018L, 1019L, 1020L), parentMatches);

        JsonNode byEmail = list(0, 20, "grace06@scale.test");
        assertEquals(1, byEmail.path("page").path("totalElements").asInt());
        assertEquals(1006L, byEmail.path("content").get(0).path("id").asLong());
    }

    @Test
    void twoHundredSearchRequestsKeepServerSideP95Under500Ms() throws Exception {
        for (int warmUp = 0; warmUp < 20; warmUp++) {
            list(warmUp % 2, 20, "scale");
        }

        List<Long> samples = new ArrayList<>(200);
        for (int sample = 0; sample < 200; sample++) {
            long startedAt = System.nanoTime();
            list(sample % 2, 20, "scale");
            samples.add((System.nanoTime() - startedAt) / 1_000_000L);
        }

        Collections.sort(samples);
        long p95 = samples.get((int) Math.ceil(0.95 * samples.size()) - 1);
        long max = samples.get(samples.size() - 1);
        System.out.println("METRIC church-selector.search p50="
                + samples.get((int) Math.ceil(0.50 * samples.size()) - 1) + "ms p95=" + p95 + "ms max=" + max + "ms");
        assertTrue(p95 < P95_BUDGET_MS, "church search p95 must be under " + P95_BUDGET_MS + " ms, was " + p95 + " ms");
    }

    private JsonNode list(int page, int size, String search) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/v1/churches")
                .param("page", String.valueOf(page))
                .param("size", String.valueOf(size));
        if (search != null) {
            request.param("search", search);
        }
        MvcResult result = mockMvc.perform(request.header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
