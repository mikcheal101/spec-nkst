package com.mikkytrionze.auth.integration;

import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.user.application.service.RateLimitService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

/**
 * T011 fail-first integration test for the 019 per-principal plus per-source
 * Redis rate limiter (R-04; FR-012 through FR-015).
 *
 * <p>EXPECTED T014 CONTRACT. This test references
 * {@code com.mikkytrionze.auth.user.application.service.RateLimitService},
 * which does not exist yet (T014 creates it). The T014 implementation MUST
 * expose, as a Spring {@code @Service} constructed from
 * {@link RateLimitConfig} plus {@link StringRedisTemplate}:
 *
 * <ul>
 *   <li>{@code void checkSignIn(String principal, String source)}: budget from
 *   {@code auth.ratelimit.signin.max-attempts} (default 5) and
 *   {@code auth.ratelimit.signin.window-minutes} (default 15).</li>
 *   <li>{@code void checkRotation(String principal, String source)}: budget from
 *   {@code auth.ratelimit.first-login.max-attempts} (default 5) and
 *   {@code auth.ratelimit.first-login.window-minutes} (default 15).</li>
 * </ul>
 *
 * <p>Each method enforces TWO independent Redis-counter-with-TTL buckets: one
 * per principal and one per source. Either bucket exhausted denies the attempt
 * by throwing {@link ApiException} with status 429, code {@code RATE_LIMITED},
 * a generic non-disclosing message, and {@code details.retryAfterSeconds} as a
 * positive number (which {@code GlobalExceptionHandler} maps to the
 * {@code Retry-After} header). A denied attempt changes no credential state
 * and writes no audit row. When Redis is unavailable the limiter fails CLOSED
 * with the same 429 denial instead of allowing the attempt or propagating the
 * Redis exception.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        // NOTE: no auth.ratelimit.store override on purpose. The T014 limiter
        // always uses Redis counters (R-04) and must fail closed when Redis is
        // down; a "local" fallback would defeat the Redis-down fail-closed test.
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestInfraConfig.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RateLimitServiceIT {

    // T014 target: com.mikkytrionze.auth.user.application.service.RateLimitService.
    // Distinct from the existing common.application.service.RateLimitService,
    // which fails OPEN on Redis errors (local fallback) and therefore cannot
    // satisfy FR-012 through FR-015.
    @Autowired
    RateLimitService rateLimitService;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    UserRepository userRepository;

    @Autowired
    AuditLogRepository auditLogRepository;

    @BeforeEach
    void resetStubCounters() {
        // T140: TestInfraConfig counters are singleton-scoped; clear per test
        // so per-principal/per-source budgets never leak across tests (429).
        TestInfraConfig.reset();
    }

    @Test
    @Order(1)
    void checkSignIn_withinBudget_allowsAttempt() {
        String principal = "rl-ok-" + UUID.randomUUID();
        String source = "10.9.0.1-" + UUID.randomUUID();
        assertDoesNotThrow(() -> rateLimitService.checkSignIn(principal, source));
    }

    @Test
    @Order(2)
    void checkSignIn_overPrincipalBudget_denies429WithRetryAfterAndNoStateChange() {
        // Same principal, fresh source per call: only the per-principal bucket can trip.
        String username = "rl-member-" + UUID.randomUUID();
        User user = userRepository.save(User.builder()
                .username(username)
                .password("$2a$10$rlmemberhashdonotuseforloginok12345678901234567890")
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .build());
        String beforePassword = user.getPassword();
        Long beforeEpoch = user.getPermissionEpoch();
        long auditsBefore = auditLogRepository.count();

        ApiException denied = null;
        for (int i = 0; i < 6; i++) {
            String source = "10.9.0.2-" + UUID.randomUUID();
            try {
                rateLimitService.checkSignIn(username, source);
            } catch (ApiException e) {
                denied = e;
                break;
            }
        }
        assertNotNull(denied, "6th sign-in attempt for one principal must be rate limited");

        // FR-013: fail-closed 429 plus Retry-After signal.
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, denied.getStatus());
        assertEquals("RATE_LIMITED", denied.getCode());
        assertNotNull(denied.getDetails(), "denial must carry retryAfterSeconds for the Retry-After header");
        Object retryAfter = denied.getDetails().get("retryAfterSeconds");
        assertInstanceOf(Number.class, retryAfter);
        assertTrue(((Number) retryAfter).longValue() > 0);

        // FR-015: non-disclosing. Same shape for every principal; never echoes it.
        assertFalse(denied.getMessage().contains(username));
        assertFalse(denied.getDetails().toString().contains(username));

        // FR-014: no state change on denial (runs before credential comparison).
        User reloaded = userRepository.findByUsername(username).orElseThrow();
        assertEquals(beforePassword, reloaded.getPassword());
        assertEquals(beforeEpoch, reloaded.getPermissionEpoch());
        assertEquals(auditsBefore, auditLogRepository.count(),
                "denied attempt must write no audit row at the limiter layer (R-04 ordering: limiter before audit; "
                + "the calling endpoint — A1/A2 FirstLoginController, A3 AuthServiceImpl, refresh RefreshTokenServiceImpl — "
                + "records exactly one rate_limited row per auth-contract §2.2)");
    }

    @Test
    @Order(3)
    void checkSignIn_sourceBudgetSharedAcrossPrincipals() {
        // Many distinct principals from one source: only the per-source bucket can trip.
        String source = "10.9.0.3-" + UUID.randomUUID();
        ApiException denied = null;
        for (int i = 0; i < 6; i++) {
            String principal = "rl-src-" + UUID.randomUUID();
            try {
                rateLimitService.checkSignIn(principal, source);
            } catch (ApiException e) {
                denied = e;
                break;
            }
        }
        assertNotNull(denied, "6th attempt from one source must be rate limited");
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, denied.getStatus());
        assertEquals("RATE_LIMITED", denied.getCode());

        // A fresh principal from a fresh source is unaffected: the limit is
        // per-principal plus per-source, not global.
        String freshPrincipal = "rl-src-fresh-" + UUID.randomUUID();
        String freshSource = "10.9.0.4-" + UUID.randomUUID();
        assertDoesNotThrow(() -> rateLimitService.checkSignIn(freshPrincipal, freshSource));
    }

    @Test
    @Order(4)
    void checkSignIn_denialIsNonDisclosingForUnknownPrincipal() {
        String unknown = "rl-ghost-" + UUID.randomUUID();
        assertTrue(userRepository.findByUsername(unknown).isEmpty());
        ApiException first = null;
        for (int i = 0; i < 6; i++) {
            try {
                rateLimitService.checkSignIn(unknown, "10.9.0.5-" + UUID.randomUUID());
            } catch (ApiException e) {
                first = e;
                break;
            }
        }
        assertNotNull(first);
        assertEquals("RATE_LIMITED", first.getCode());
        // Identical, generic shape whether or not the principal exists (FR-015).
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, first.getStatus());
        assertFalse(first.getMessage().contains(unknown));
    }

    @Test
    @Order(5)
    void checkRotation_overBudget_denies429WithRetryAfter() {
        String principal = "rl-rot-" + UUID.randomUUID();
        ApiException denied = null;
        for (int i = 0; i < 6; i++) {
            String source = "10.9.0.6-" + UUID.randomUUID();
            try {
                rateLimitService.checkRotation(principal, source);
            } catch (ApiException e) {
                denied = e;
                break;
            }
        }
        assertNotNull(denied, "6th rotation attempt for one principal must be rate limited");
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, denied.getStatus());
        assertEquals("RATE_LIMITED", denied.getCode());
        assertNotNull(denied.getDetails());
        assertInstanceOf(Number.class, denied.getDetails().get("retryAfterSeconds"));
        assertTrue(((Number) denied.getDetails().get("retryAfterSeconds")).longValue() > 0);
    }

    @Test
    @Order(6)
    void checkSignIn_redisDown_failsClosedWith429() {
        // Simulate a Redis outage behind the shared test mock, then restore it
        // so no other test class in this JVM observes the outage.
        ValueOperations<String, String> failingOps = Mockito.mock(ValueOperations.class);
        lenient().when(redisTemplate.opsForValue()).thenAnswer(inv -> failingOps);
        Mockito.doThrow(new RedisConnectionFailureException("Redis down (T011 simulation)"))
                .when(failingOps).increment(anyString());
        try {
            ApiException denied = assertThrows(ApiException.class,
                    () -> rateLimitService.checkSignIn(
                            "rl-down-" + UUID.randomUUID(), "10.9.0.7-" + UUID.randomUUID()),
                    "Redis outage must fail CLOSED, never allow the attempt");
            assertEquals(HttpStatus.TOO_MANY_REQUESTS, denied.getStatus());
            assertEquals("RATE_LIMITED", denied.getCode());
            assertNotNull(denied.getDetails());
            assertInstanceOf(Number.class, denied.getDetails().get("retryAfterSeconds"));
        } finally {
            // Restore TestInfraConfig-style working stubbing on the shared
            // static counter map so no other test in this JVM observes the outage.
            TestInfraConfig.reset();
            ValueOperations<String, String> ops = Mockito.mock(ValueOperations.class);
            lenient().when(redisTemplate.opsForValue()).thenReturn(ops);
            lenient().when(ops.increment(anyString())).thenAnswer(
                    inv -> TestInfraConfig.COUNTERS.computeIfAbsent(inv.getArgument(0),
                            k -> new java.util.concurrent.atomic.AtomicLong()).incrementAndGet());
        }
    }

    @SuppressWarnings("unused")
    private static long auditCountFor(AuditLogRepository repo) {
        return repo.count();
    }
}
