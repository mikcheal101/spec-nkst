package com.mikkytrionze.auth.integration;

import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.api.request.RefreshTokenRequest;
import com.mikkytrionze.auth.user.api.response.RefreshTokenResponse;
import com.mikkytrionze.auth.user.application.service.RefreshTokenServiceImpl;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.RefreshToken;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.RefreshTokenRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T174 (019; Odin H2) — two threads refresh the same token concurrently.
 * Exactly one must succeed (HTTP 200 equivalent) and exactly one must fail
 * closed (401 {@code INVALID_CREDENTIALS}); exactly one successor row may be
 * issued across both threads (single-winner proof — no double mint).
 *
 * <p>Which failure mode the loser takes depends on timing (blocked until the
 * winner commits, then the reuse path; or lock timeout, then the lock-timeout
 * path), but both deny with the same generic 401 and neither mints a second
 * successor. The strict reuse revocation may mark the single successor revoked
 * after the fact, so liveness of the successor is intentionally NOT asserted
 * here — single issuance is the deterministic property.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        // T174: isolated in-memory database (own URL, hence own Spring
        // context). The module's other ITs share one mem database across
        // contexts with independently-allocated ids; inserting race users
        // into that shared database tipped the counts into PK collisions,
        // so this class stays on a database of its own.
        "spring.datasource.url=jdbc:h2:mem:refreshconcurrenttestdb;DB_CLOSE_DELAY=-1;MODE=MYSQL",
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestInfraConfig.class)
class RefreshTokenConcurrentRefreshIT {

    @Autowired
    RefreshTokenServiceImpl refreshTokenService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    RefreshTokenRepository refreshTokenRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @BeforeEach
    void resetCounters() {
        TestInfraConfig.reset();
    }

    @Test
    void concurrentRefreshOfSameToken_singleWinner() throws Exception {
        String username = "race-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        User user = userRepository.save(User.builder()
                .username(username)
                .password(passwordEncoder.encode("Str0ng!Passw0rd9"))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .mustChangePassword(false)
                .build());
        RefreshToken original = refreshTokenService.createRefreshToken(username);
        String token = original.getToken();
        String familyId = original.getFamilyId();
        assertNotNull(familyId);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch go = new CountDownLatch(1);
            Future<Object> first = pool.submit(() -> raceOnce(token, ready, go));
            Future<Object> second = pool.submit(() -> raceOnce(token, ready, go));
            assertTrue(ready.await(10, TimeUnit.SECONDS), "both racers must start");
            go.countDown();
            Object firstResult = first.get(30, TimeUnit.SECONDS);
            Object secondResult = second.get(30, TimeUnit.SECONDS);

            long successes = List.of(firstResult, secondResult).stream()
                    .filter(r -> r instanceof RefreshTokenResponse).count();
            long denials = List.of(firstResult, secondResult).stream()
                    .filter(r -> r instanceof ApiException).count();
            assertEquals(1, successes, "exactly one concurrent refresh must succeed");
            assertEquals(1, denials, "exactly one concurrent refresh must fail closed");
            ApiException denial = (ApiException) List.of(firstResult, secondResult).stream()
                    .filter(r -> r instanceof ApiException).findFirst().orElseThrow();
            assertEquals(401, denial.getStatus().value());
            assertEquals("INVALID_CREDENTIALS", denial.getCode());

            List<RefreshToken> family = refreshTokenRepository.findAll().stream()
                    .filter(t -> familyId.equals(t.getFamilyId()))
                    .toList();
            assertEquals(2, family.size(),
                    "exactly one successor may be issued across both threads (single winner)");
            RefreshToken reloadedOriginal = refreshTokenRepository.findByToken(token).orElseThrow();
            assertNotNull(reloadedOriginal.getRevokedAt(), "the original token must be revoked");
            assertNotNull(reloadedOriginal.getReplacedByJti(), "the original must link to its single successor");
            long rotated = family.stream().filter(t -> t.getRotatedAt() != null).count();
            assertEquals(1, rotated, "exactly one rotation may be recorded for the family");
            assertTrue(userRepository.findById(user.getId()).isPresent());
        } finally {
            pool.shutdownNow();
        }
    }

    private Object raceOnce(String token, CountDownLatch ready, CountDownLatch go) {
        ready.countDown();
        try {
            assertTrue(go.await(10, TimeUnit.SECONDS), "race gate must open");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return e;
        }
        try {
            return refreshTokenService.getRefreshToken(new RefreshTokenRequest(token));
        } catch (ApiException e) {
            return e;
        }
    }

    @Test
    void singleRefresh_stillRotatesNormally() {
        String username = "solo-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        userRepository.save(User.builder()
                .username(username)
                .password(passwordEncoder.encode("Str0ng!Passw0rd9"))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .mustChangePassword(false)
                .build());
        RefreshToken original = refreshTokenService.createRefreshToken(username);

        RefreshTokenResponse response = refreshTokenService.getRefreshToken(
                new RefreshTokenRequest(original.getToken()));

        assertNotNull(response.getRefreshToken());
        assertTrue(response.getRefreshToken().length() > 0);
        RefreshToken reloaded = refreshTokenRepository.findByToken(original.getToken()).orElseThrow();
        assertNotNull(reloaded.getRevokedAt());
        assertEquals("ROTATED", reloaded.getRevocationReason());
        Instant before = Instant.now().minus(1, ChronoUnit.HOURS);
        assertTrue(reloaded.getRevokedAt().isAfter(before));
        assertNull(refreshTokenRepository.findByToken(response.getRefreshToken()).orElseThrow().getRevokedAt());
    }
}
