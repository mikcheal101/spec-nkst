package com.mikkytrionze.churchmanagement.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.security.TokenRevocationService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
import org.springframework.test.web.servlet.MvcResult;

/**
 * T039 race: concurrent upgrades yield one winner, one 409, and exactly one
 * audit event per completed transition. Fails until optimistic locking lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MemberTierTransitionRaceIT {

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
    void concurrentUpgrades_yieldOneWinnerOne409AndOneAuditEvent() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-race", MemberTierFixtures.adminClaims(1L));
        String body = MemberTierFixtures.transitionBody(
                6001L, 1L, "UPGRADE_TO_STANDARD", 0L, "{\"onboardingComplete\":true}");
        long auditBefore = auditCount();

        CountDownLatch gate = new CountDownLatch(1);
        Callable<Integer> attempt = () -> {
            gate.await(10, TimeUnit.SECONDS);
            MvcResult result = mockMvc.perform(post(TRANSITIONS_URL)
                            .header("Authorization", admin)
                            .header("X-Correlation-ID", MemberTierFixtures.correlationId())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andReturn();
            return result.getResponse().getStatus();
        };

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(attempt);
            Future<Integer> second = pool.submit(attempt);
            gate.countDown();
            List<Integer> statuses =
                    List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));

            assertThat(statuses)
                    .as("concurrent upgrades yield exactly one winner and one 409 loser")
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(auditCount() - auditBefore)
                    .as("exactly one audit event exists for the completed transition")
                    .isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private long auditCount() {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_log", Long.class);
        return count == null ? 0 : count;
    }
}
