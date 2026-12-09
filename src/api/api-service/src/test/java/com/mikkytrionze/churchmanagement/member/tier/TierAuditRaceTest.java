package com.mikkytrionze.churchmanagement.member.tier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.churchmanagement.member.support.MemberTierFixtures;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T078 concurrency: concurrent writers produce one winner, one 409 loser, and
 * exactly one audit event for the completed transition. Fails until the
 * transactional outbox coupling lands.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
        "tier.fixtures.isolation=020"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class TierAuditRaceTest {

    private static final String TRANSITIONS_URL = "/api/v1/members/tier/transitions";

    @MockitoBean TokenRevocationService tokenRevocationService;

    /**
     * The race proof covers HTTP statuses plus the audit ledger only. The
     * after-commit outbox publish would otherwise block on Kafka metadata
     * (up to {@code max.block.ms}) wherever no broker listens — locally the
     * compose Kafka masks this, in CI nothing does and both racers hang past
     * the future timeout. A no-op publisher keeps the outbox insert itself
     * (same transaction, still asserted via the ledger) while removing the
     * ambient-broker dependence.
     */
    @MockitoBean MemberEventPublisher memberEventPublisher;

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void seedTierRows() {
        MemberTierFixtures.seedTierData(jdbcTemplate);
    }

    @Test
    void concurrentDowngrades_recordExactlyOneAuditEvent() throws Exception {
        String admin = MemberTierFixtures.bearer(
                jwtUtil, "admin-ar", MemberTierFixtures.adminClaims(1L));
        String body = MemberTierFixtures.transitionBody(
                9001L, 1L, "DOWNGRADE", 2L, "{\"reason\":\"Evidence lapsed\"}");
        long auditBefore = auditLogRepository.count();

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

            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
            assertThat(auditLogRepository.count() - auditBefore)
                    .as("loser records no transition audit; winner records exactly one")
                    .isEqualTo(1);
            assertThat(auditLogRepository.search(
                            "TIER_DOWNGRADED", null, null, "MEMBER_TIER",
                            null, PageRequest.of(0, 50)).getTotalElements())
                    .isGreaterThanOrEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
