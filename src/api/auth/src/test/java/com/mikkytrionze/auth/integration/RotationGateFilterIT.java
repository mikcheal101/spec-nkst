package com.mikkytrionze.auth.integration;

import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T021 fail-first filter-level test for the 019 rotation gate (FR-004 through FR-006,
 * auth-contract &sect;2.3 and &sect;3&ndash;4, research R-01).
 *
 * <p>T027 CONTRACT. The rotation-gate filters
 * ({@code AuthTokenFilter} plus {@code SecurityStateFilter} in {@code auth}, and
 * {@code JwtAuthFilter} in {@code api-service}) MUST, after T027:
 *
 * <ul>
 *   <li>Deny every authenticated call from a non-rotated principal with authoritative
 *   {@code 403 ROTATION_REQUIRED} (fail closed), using an exact-path allow-list that
 *   reaches only sign-in, refresh, first-login rotation, onboarding status read, and
 *   sign-out.</li>
 *   <li>Write one audit row per denial and make no other state change.</li>
 *   <li>Re-evaluate rotation state against authoritative database state on refresh, so
 *   the new token keeps the gate while rotation is incomplete (refresh never clears
 *   the gate).</li>
 * </ul>
 *
 * <p>This test is written FIRST and MUST FAIL before T027: the current gate denies
 * with {@code 403 AUTH_SECURITY_STATE_REQUIRED} instead of the authoritative
 * {@code 403 ROTATION_REQUIRED} code.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "auth.ratelimit.store=local",
        "auth.ratelimit.signin.max-attempts=100",
        "auth.ratelimit.signin.window-minutes=15",
        "auth.ratelimit.refresh.max-requests=100",
        "auth.ratelimit.refresh.window-minutes=15",
        "auth.ratelimit.first-login.max-attempts=100",
        "auth.ratelimit.first-login.window-minutes=15",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestInfraConfig.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RotationGateFilterIT {

    private static final String TEMPORARY_PASSWORD = "Temp0rary!Passw0rd";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    AuditLogRepository auditLogRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @BeforeEach
    void resetStubCounters() {
        // T140: clear singleton stub counters so budgets never leak across tests.
        TestInfraConfig.reset();
    }

    @Test
    @Order(1)
    void directBypass_withNonRotatedSession_deniedFailClosedWithAuditAndNoStateChange() throws Exception {
        String username = "gate-member-" + UUID.randomUUID();
        User member = provisionGatedMember(username);

        long versionBefore = member.getCredentialStateVersion();
        String hashBefore = member.getPassword();
        long auditsBefore = auditLogRepository.count();

        Tokens tokens = signIn(username, TEMPORARY_PASSWORD);

        // A direct call to a protected, non-allow-listed endpoint with a limited
        // (non-rotated) session must fail closed with the authoritative code.
        MvcResult denied = mockMvc.perform(get("/api/v1/me/permissions")
                        .header("Authorization", "Bearer " + tokens.accessToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("ROTATION_REQUIRED"))
                .andExpect(jsonPath("$.correlationId", not(emptyOrNullString())))
                .andReturn();

        // FR-018 through FR-020: no secret material leaks in the denial body.
        String denialBody = denied.getResponse().getContentAsString();
        assertFalse(denialBody.contains(TEMPORARY_PASSWORD),
                "denial body must not echo the temporary password");
        assertFalse(denialBody.contains(tokens.accessToken),
                "denial body must not echo the access token");

        // One audit row per denial (the only permitted state change).
        assertTrue(auditLogRepository.count() > auditsBefore,
                "direct bypass denial must write an audit row");
        assertTrue(auditLogRepository.findAll().stream()
                        .anyMatch(a -> "DENIED".equals(a.getOutcome())
                                && String.valueOf(member.getId()).equals(a.getResourceId())),
                "denial audit row must reference the gated member with outcome DENIED");

        // No state change except audit: the gate stays armed.
        User reloaded = userRepository.findByUsername(username).orElseThrow();
        assertTrue(reloaded.isMustChangePassword(),
                "denied bypass must not clear mustChangePassword");
        assertEquals(versionBefore, reloaded.getCredentialStateVersion(),
                "denied bypass must not bump the credential epoch");
        assertEquals(hashBefore, reloaded.getPassword(),
                "denied bypass must not alter the stored credential hash");
    }

    @Test
    @Order(2)
    void refresh_keepsGate_newTokenStillDeniedWithRotationRequired() throws Exception {
        String username = "gate-refresh-" + UUID.randomUUID();
        User member = provisionGatedMember(username);
        Tokens tokens = signIn(username, TEMPORARY_PASSWORD);

        // Refresh re-evaluates rotation state against authoritative data: the new
        // token keeps the gate while rotation is incomplete.
        MvcResult refreshed = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + tokens.refreshToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.securityState.mustChangePassword").value(true))
                .andExpect(jsonPath("$.securityState.credentialState").value("TEMPORARY"))
                .andReturn();

        String newAccessToken = extract(refreshed.getResponse().getContentAsString(), "accessToken");
        assertFalse(newAccessToken.isBlank(), "refresh must return a new access token");

        // The refreshed token is still gated on every non-allow-listed endpoint.
        mockMvc.perform(get("/api/v1/me/permissions")
                        .header("Authorization", "Bearer " + newAccessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("ROTATION_REQUIRED"));

        User reloaded = userRepository.findByUsername(username).orElseThrow();
        assertTrue(reloaded.isMustChangePassword(),
                "refresh must never clear the rotation gate");
        assertEquals(member.getCredentialStateVersion(), reloaded.getCredentialStateVersion(),
                "refresh must not bump the credential epoch");
    }

    private User provisionGatedMember(String username) {
        User member = User.builder()
                .username(username)
                .password(passwordEncoder.encode(TEMPORARY_PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .mustChangePassword(true)
                .passwordIssuedAt(Instant.now())
                .temporaryPasswordExpiresAt(Instant.now().plus(7, ChronoUnit.DAYS))
                .build();
        return userRepository.save(member);
    }

    private Tokens signIn(String username, String password) throws Exception {
        MvcResult signIn = mockMvc.perform(post("/api/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(header().string("X-Correlation-ID", not(emptyOrNullString())))
                .andReturn();
        String body = signIn.getResponse().getContentAsString();
        return new Tokens(extract(body, "accessToken"), extract(body, "refreshToken"));
    }

    private static String extract(String body, String field) {
        String key = "\"" + field + "\":\"";
        int start = body.indexOf(key);
        if (start < 0) {
            throw new IllegalStateException("response has no field " + field + ": " + body);
        }
        start += key.length();
        return body.substring(start, body.indexOf('"', start));
    }

    private record Tokens(String accessToken, String refreshToken) {
    }
}
