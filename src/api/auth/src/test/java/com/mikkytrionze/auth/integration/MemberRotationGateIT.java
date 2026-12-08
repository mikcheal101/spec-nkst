package com.mikkytrionze.auth.integration;

import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.domain.model.AuditLog;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T023 (US1, FR-004 through FR-006; spec.md US1 acceptance scenario 5).
 *
 * <p>Fail-first integration proof for the 019 rotation gate: a session that has not
 * completed rotation calls a non-allow-listed authenticated endpoint directly. The
 * backend is authoritative and must deny the call fail-closed with
 * {@code 403 ROTATION_REQUIRED}, write a denial audit row, and change no other
 * state.</p>
 *
 * <p>The representative target is {@code GET /api/v1/me/permissions}: it is
 * authenticated, it is not on the gated allow-list (rotation, refresh, sign-out,
 * onboarding status/profile reads), and it carries no method security, so the
 * observed decision comes from the gate filters rather than an authorization
 * helper. The same filter path guards every other authenticated operation,
 * including onboarding contract writes.</p>
 *
 * <p>EXPECTED TO FAIL before T027: the current {@code SecurityStateFilter} denies
 * gated accounts with legacy code {@code AUTH_SECURITY_STATE_REQUIRED}. T027
 * extends and verifies the rotation-gate filters with the authoritative-DB check,
 * the exact-path allow-list, and the fail-closed authoritative denial code
 * {@code ROTATION_REQUIRED} from {@code contracts/auth-contract.md} section 2.3.
 * When this test fails, it must fail on the {@code code == ROTATION_REQUIRED}
 * assertion — not on setup, token validity, audit, or state assertions.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "auth.ratelimit.store=local",
        "auth.internal.service-token=rotation-gate-it-token",
        "auth.ratelimit.signin.max-attempts=50",
        "auth.ratelimit.refresh.max-requests=50",
        "auth.ratelimit.first-login.max-attempts=50",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestInfraConfig.class)
class MemberRotationGateIT {

    private static final String PROTECTED = "/api/v1/me/permissions";
    private static final String TEMPORARY_PASSWORD = "Temp!Passw0rd-019-T023";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtUtil jwtUtil;

    @BeforeEach
    void resetStubCounters() {
        // T140: clear singleton stub counters so budgets never leak across tests.
        TestInfraConfig.reset();
    }

    @Test
    void nonRotatedSession_directAuthenticatedCall_isDeniedFailClosedWithRotationRequired() throws Exception {
        User user = createNonRotatedUser();
        String bearer = bearer(user);
        String userId = String.valueOf(user.getId());

        String passwordBefore = user.getPassword();
        boolean mustChangeBefore = user.isMustChangePassword();
        long epochBefore = user.getCredentialStateVersion();
        long permEpochBefore = user.getPermissionEpoch();
        String fullNameBefore = user.getFullName();
        String emailBefore = user.getEmail();
        String phoneBefore = user.getPhoneNumber();
        long auditsBefore = auditLogRepository.count();

        MvcResult result = mockMvc.perform(get(PROTECTED)
                        .header("Authorization", bearer)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(header().exists("X-Correlation-ID"))
                // Authoritative 019 denial code (auth-contract.md section 2.3).
                // Pre-T027 the filter returns AUTH_SECURITY_STATE_REQUIRED here.
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("ROTATION_REQUIRED"))
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value(PROTECTED))
                .andExpect(jsonPath("$.correlationId").exists())
                .andReturn();

        // Fail-closed audit: the denial writes exactly the audit trail and nothing else.
        long auditsAfter = auditLogRepository.count();
        assertTrue(auditsAfter > auditsBefore,
                "rotation-gate denial must write a denial audit row");
        List<AuditLog> denials = auditLogRepository.findAll().stream()
                .filter(a -> userId.equals(a.getResourceId()))
                .filter(a -> "DENIED".equals(a.getOutcome()))
                .toList();
        assertFalse(denials.isEmpty(),
                "expected at least one DENIED audit row for the gated user");

        // No state change except audit (US1 acceptance scenario 5).
        User reloaded = userRepository.findByUsername(user.getUsername()).orElseThrow();
        assertEquals(passwordBefore, reloaded.getPassword(), "denial must not rotate or clear the credential");
        assertEquals(mustChangeBefore, reloaded.isMustChangePassword(), "gate must stay active after denial");
        assertEquals(true, reloaded.isMustChangePassword(), "non-rotated session must still require rotation");
        assertEquals(epochBefore, reloaded.getCredentialStateVersion(), "denial must not bump the credential epoch");
        assertEquals(permEpochBefore, reloaded.getPermissionEpoch(), "denial must not touch the permission epoch");
        assertEquals(fullNameBefore, reloaded.getFullName(), "denial must not touch profile state");
        assertEquals(emailBefore, reloaded.getEmail(), "denial must not touch profile state");
        assertEquals(phoneBefore, reloaded.getPhoneNumber(), "denial must not touch profile state");
        assertEquals(AccountStatus.ACTIVE, reloaded.getAccountStatus(), "denial must not change account status");

        // No secret leak in the denial envelope or in the new audit rows.
        String body = result.getResponse().getContentAsString();
        assertNotNull(body);
        assertFalse(body.contains(TEMPORARY_PASSWORD), "denial response must not echo the temporary password");
        for (AuditLog audit : denials) {
            String searchable = "" + audit.getAction() + audit.getReasonCode()
                    + audit.getBeforeJson() + audit.getAfterJson();
            assertFalse(searchable.contains(TEMPORARY_PASSWORD),
                    "audit rows must never carry plaintext passwords (FR-018)");
        }
    }

    private User createNonRotatedUser() {
        String username = "rot-gate-" + UUID.randomUUID().toString().substring(0, 8);
        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode(TEMPORARY_PASSWORD))
                .fullName("Rotation Gate Member")
                .email(username + "@example.test")
                .phoneNumber("25670" + String.format("%06d", Math.abs(username.hashCode()) % 1_000_000))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .credentialStateVersion(1L)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plusSeconds(86_400))
                .passwordIssuedAt(Instant.now())
                .build();
        return userRepository.save(user);
    }

    private String bearer(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", user.getId());
        claims.put("perm_epoch", user.getPermissionEpoch());
        claims.put(SecurityState.CLAIM_MUST_CHANGE_PASSWORD, true);
        claims.put(SecurityState.CLAIM_ONBOARDING_REQUIRED, true);
        claims.put(SecurityState.CLAIM_ONBOARDING_MISSING, List.of(SecurityState.ONBOARDING_MISSING_PASSWORD));
        claims.put(SecurityState.CLAIM_CREDENTIAL_STATE, SecurityState.CREDENTIAL_STATE_TEMPORARY);
        claims.put(SecurityState.CLAIM_CREDENTIAL_EPOCH, user.getCredentialStateVersion());
        claims.put(SecurityState.CLAIM_SECURITY_STATE_VERSION, (long) SecurityState.SECURITY_STATE_VERSION);
        return "Bearer " + jwtUtil.generateToken(user.getUsername(), 3_600_000L, "access", claims);
    }
}
