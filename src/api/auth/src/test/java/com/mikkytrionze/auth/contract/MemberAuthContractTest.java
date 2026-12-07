package com.mikkytrionze.auth.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.domain.model.AuditLog;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import com.mikkytrionze.role.application.dto.ERole;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
import org.springframework.test.web.servlet.ResultActions;

/**
 * T022 — contract tests for {@code contracts/auth-contract.md} version 1.0.0.
 *
 * <p>Covers operation A1 (first login with temporary password), operation A2
 * (forced rotation), and operation A3 (standard login with rotated
 * credentials): success shapes, {@code INVALID_CREDENTIALS},
 * {@code TEMPORARY_PASSWORD_EXPIRED}, authoritative {@code 403
 * ROTATION_REQUIRED}, {@code 409 ROTATION_ALREADY_COMPLETED}, the {@code 422}
 * violation list, and {@code 429} with {@code Retry-After}. Every denial
 * asserts the shared error envelope and, for rate limits, the
 * {@code Retry-After} header.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "auth.ratelimit.store=local",
        "auth.internal.service-token=contract-test-token",
        "auth.ratelimit.signin.max-attempts=50",
        "auth.ratelimit.refresh.max-requests=50",
        "auth.ratelimit.first-login.max-attempts=50",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.MockMvcObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestInfraConfig.class)
class MemberAuthContractTest {

    private static final String FIRST_LOGIN_PATH = "/api/v1/auth/first-login";
    private static final String ROTATE_PATH = "/api/v1/auth/first-login/change-password";
    private static final String SIGN_IN_PATH = "/api/v1/auth/sign-in";
    private static final String PROTECTED_PATH = "/api/v1/me/permissions";
    private static final String TEMPORARY_PASSWORD = "Temp0rary!Pass1";
    private static final String ROTATED_PASSWORD = "N3w!SecurePassphrase";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired PermissionRepository permissionRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired RateLimitConfig rateLimitConfig;
    @Autowired JwtUtil jwtUtil;
    @Autowired AuditLogRepository auditLogRepository;

    @BeforeEach
    void ensureBaselineRoles() {
        TestInfraConfig.reset();
        ensureRole(ERole.MEMBER_UNBAPTISED, Set.of());
    }

    // ---------------------------------------------------------------------------------
    // A1 — First login with temporary password
    // ---------------------------------------------------------------------------------

    @Test
    void a1_firstLoginSuccess_returnsLimitedSession() throws Exception {
        String username = temporaryUser("a1-ok", false).getUsername();

        mockMvc.perform(post(FIRST_LOGIN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody(username, TEMPORARY_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.rotationRequired").value(true))
                .andExpect(jsonPath("$.credentialState").value("TEMPORARY"))
                .andExpect(jsonPath("$.fullName").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    @Test
    void a1_wrongTemporaryPassword_returns401InvalidCredentials() throws Exception {
        String username = temporaryUser("a1-bad", false).getUsername();

        assertError(mockMvc.perform(post(FIRST_LOGIN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody(username, "Wrong!Passw0rd9"))),
                401, "INVALID_CREDENTIALS", FIRST_LOGIN_PATH);
    }

    @Test
    void a1_unknownUsername_disclosesNothing() throws Exception {
        String known = temporaryUser("a1-known", false).getUsername();

        MvcResult unknown = mockMvc.perform(post(FIRST_LOGIN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody("ghost-" + UUID.randomUUID(), "Wrong!Passw0rd9")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn();
        MvcResult wrongPassword = mockMvc.perform(post(FIRST_LOGIN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody(known, "Wrong!Passw0rd9")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn();

        String unknownMessage = JsonPath.read(unknown.getResponse().getContentAsString(), "$.message");
        String wrongPasswordMessage = JsonPath.read(
                wrongPassword.getResponse().getContentAsString(), "$.message");
        assertThat(unknownMessage).isEqualTo(wrongPasswordMessage);
        assertThat(unknownMessage).doesNotContain("ghost-");
    }

    @Test
    void a1_expiredTemporaryPassword_returns401Expired() throws Exception {
        String username = temporaryUser("a1-expired", true).getUsername();

        MvcResult result = assertError(mockMvc.perform(post(FIRST_LOGIN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody(username, TEMPORARY_PASSWORD))),
                401, "TEMPORARY_PASSWORD_EXPIRED", FIRST_LOGIN_PATH).andReturn();
        String message = JsonPath.read(result.getResponse().getContentAsString(), "$.message");
        assertThat(message.toLowerCase()).contains("provision");
    }

    @Test
    void a1_blankUsername_returns422WithViolationList() throws Exception {
        mockMvc.perform(post(FIRST_LOGIN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody("   ", TEMPORARY_PASSWORD)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.violations").isArray())
                .andExpect(jsonPath("$.details.violations[0]").exists());
    }

    @Test
    void a1_blankTemporaryPassword_returns422WithViolationList() throws Exception {
        String username = temporaryUser("a1-blank", false).getUsername();

        mockMvc.perform(post(FIRST_LOGIN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody(username, "")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.violations").isArray())
                .andExpect(jsonPath("$.details.violations[0]").exists());
    }

    @Test
    void a1_rateLimited_returns429WithRetryAfter() throws Exception {
        String username = temporaryUser("a1-limit", false).getUsername();
        int previous = rateLimitConfig.getFirstLoginMaxAttempts();
        rateLimitConfig.setFirstLoginMaxAttempts(1);
        try {
            mockMvc.perform(post(FIRST_LOGIN_PATH)
                            .with(request -> { request.setRemoteAddr("10.9.0.1"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(firstLoginBody(username, "Wrong!Passw0rd9")))
                    .andExpect(status().isUnauthorized());

            assertError(mockMvc.perform(post(FIRST_LOGIN_PATH)
                            .with(request -> { request.setRemoteAddr("10.9.0.1"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(firstLoginBody(username, TEMPORARY_PASSWORD))),
                    429, "RATE_LIMITED", FIRST_LOGIN_PATH);
        } finally {
            rateLimitConfig.setFirstLoginMaxAttempts(previous);
        }
    }

    // ---------------------------------------------------------------------------------
    // A2 — Forced rotation
    // ---------------------------------------------------------------------------------

    @Test
    void a2_rotationSuccess_unlocksSessionAndInvalidatesTemporaryPassword() throws Exception {
        User user = temporaryUser("a2-ok", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);

        mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody(TEMPORARY_PASSWORD, ROTATED_PASSWORD, ROTATED_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rotationRequired").value(false))
                .andExpect(jsonPath("$.credentialState").value("ACTIVE"));

        assertError(mockMvc.perform(post(SIGN_IN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(user.getUsername(), TEMPORARY_PASSWORD))),
                401, "INVALID_CREDENTIALS", SIGN_IN_PATH);
    }

    @Test
    void a2_rotationSuccess_writesExactlyTwoAuditRows_outcomePlusSessionCutoff() throws Exception {
        // T100 (FR-016/FR-017; auth-contract §4.6): success writes exactly 2 rows —
        // one auth.rotation.success outcome row plus one AUTH_SESSION_CUTOFF
        // session-revocation row. The cutoff is expected security evidence and
        // must never be suppressed.
        User user = temporaryUser("a2-audit", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);
        String userId = String.valueOf(user.getId());

        mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody(TEMPORARY_PASSWORD, ROTATED_PASSWORD, ROTATED_PASSWORD)))
                .andExpect(status().isOk());

        List<AuditLog> successRows = auditLogRepository.findAll().stream()
                .filter(a -> userId.equals(a.getResourceId()))
                .filter(a -> "auth.rotation.success".equals(a.getAction()))
                .toList();
        List<AuditLog> cutoffRows = auditLogRepository.findAll().stream()
                .filter(a -> userId.equals(a.getResourceId()))
                .filter(a -> "AUTH_SESSION_CUTOFF".equals(a.getAction()))
                .toList();
        assertThat(successRows).hasSize(1);
        assertThat(cutoffRows).hasSize(1);
        assertThat(cutoffRows.get(0).getReasonCode()).isEqualTo("CREDENTIAL_ROTATED");
        assertThat(cutoffRows.get(0).getOutcome()).isEqualTo("SUCCESS");
        long totalForUser = auditLogRepository.findAll().stream()
                .filter(a -> userId.equals(a.getResourceId()))
                .filter(a -> "auth.rotation.success".equals(a.getAction())
                        || "AUTH_SESSION_CUTOFF".equals(a.getAction()))
                .count();
        assertThat(totalForUser).isEqualTo(2);
    }

    @Test
    void a2_wrongCurrentPassword_writesExactlyOneDeniedRowAndNoCutoff() throws Exception {
        // T100: non-success outcomes keep exactly 1 row and no session cutoff.
        User user = temporaryUser("a2-audit-denied", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);
        String userId = String.valueOf(user.getId());

        assertError(mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody("Wrong!Passw0rd9", ROTATED_PASSWORD, ROTATED_PASSWORD))),
                401, "INVALID_CREDENTIALS", ROTATE_PATH);

        List<AuditLog> deniedRows = auditLogRepository.findAll().stream()
                .filter(a -> userId.equals(a.getResourceId()))
                .filter(a -> "auth.rotation.denied".equals(a.getAction()))
                .toList();
        List<AuditLog> cutoffRows = auditLogRepository.findAll().stream()
                .filter(a -> userId.equals(a.getResourceId()))
                .filter(a -> "AUTH_SESSION_CUTOFF".equals(a.getAction()))
                .toList();
        assertThat(deniedRows).hasSize(1);
        assertThat(cutoffRows).isEmpty();
    }

    @Test
    void a2_wrongCurrentPassword_returns401InvalidCredentials() throws Exception {
        User user = temporaryUser("a2-wrong", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);

        assertError(mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody("Wrong!Passw0rd9", ROTATED_PASSWORD, ROTATED_PASSWORD))),
                401, "INVALID_CREDENTIALS", ROTATE_PATH);
    }

    @Test
    void a2_disabledAccount_returns401InvalidCredentialsAndKeepsGate() throws Exception {
        User user = temporaryUser("a2-disabled", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);
        user.setAccountStatus(AccountStatus.DISABLED);
        userRepository.save(user);

        assertError(mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody(TEMPORARY_PASSWORD, ROTATED_PASSWORD, ROTATED_PASSWORD))),
                401, "INVALID_CREDENTIALS", ROTATE_PATH);

        assertThat(userRepository.findById(user.getId()).orElseThrow().isMustChangePassword()).isTrue();
    }

    @Test
    void a2_expiredTemporaryPassword_returns401InvalidCredentials() throws Exception {
        // Sign-in correctly denies expired credentials, so no session token is
        // obtainable that way — mint the limited-session token directly with the
        // same claim shape as a real sign-in, then assert A2 denies it closed.
        User user = temporaryUser("a2-exp", true);
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", user.getId());
        claims.put("perm_epoch", user.getPermissionEpoch());
        claims.put(SecurityState.CLAIM_MUST_CHANGE_PASSWORD, true);
        claims.put(SecurityState.CLAIM_ONBOARDING_REQUIRED, true);
        claims.put(SecurityState.CLAIM_ONBOARDING_MISSING,
                List.of(SecurityState.ONBOARDING_MISSING_PASSWORD));
        claims.put(SecurityState.CLAIM_CREDENTIAL_STATE, SecurityState.CREDENTIAL_STATE_TEMPORARY);
        claims.put(SecurityState.CLAIM_CREDENTIAL_EPOCH, user.getCredentialStateVersion());
        claims.put(SecurityState.CLAIM_SECURITY_STATE_VERSION,
                (long) SecurityState.SECURITY_STATE_VERSION);
        String token = jwtUtil.generateToken(user.getUsername(), 3_600_000L, "access", claims);

        assertError(mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody(TEMPORARY_PASSWORD, ROTATED_PASSWORD, ROTATED_PASSWORD))),
                401, "INVALID_CREDENTIALS", ROTATE_PATH);
    }

    @Test
    void a2_reuseOfTemporaryPassword_returns422AndKeepsGate() throws Exception {
        User user = temporaryUser("a2-reuse", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);

        mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody(TEMPORARY_PASSWORD, TEMPORARY_PASSWORD, TEMPORARY_PASSWORD)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.violations").isArray());

        assertThat(userRepository.findById(user.getId()).orElseThrow().isMustChangePassword()).isTrue();
    }

    @Test
    void a2_weakPassword_returns422WithViolationList() throws Exception {
        User user = temporaryUser("a2-weak", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);

        mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody(TEMPORARY_PASSWORD, "short1!A", "short1!A")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.violations").isArray())
                .andExpect(jsonPath("$.details.violations[0]").exists());
    }

    @Test
    void a2_confirmMismatch_returns422() throws Exception {
        User user = temporaryUser("a2-mismatch", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);

        mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody(TEMPORARY_PASSWORD, ROTATED_PASSWORD, "Different!Passw0rd")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.violations").isArray());
    }

    @Test
    void a2_missingFields_returns422WithViolationList() throws Exception {
        User user = temporaryUser("a2-missing", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);

        mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"\",\"newPassword\":\"\",\"confirmPassword\":\"\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.violations").isArray());
    }

    @Test
    void a2_repeatAfterSuccess_isRejectedClosed() throws Exception {
        User user = temporaryUser("a2-repeat", false);
        String limitedToken = signIn(user.getUsername(), TEMPORARY_PASSWORD);
        String body = rotateBody(TEMPORARY_PASSWORD, ROTATED_PASSWORD, ROTATED_PASSWORD);

        mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + limitedToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        String freshToken = signIn(user.getUsername(), ROTATED_PASSWORD);
        MvcResult repeat = mockMvc.perform(post(ROTATE_PATH)
                        .header("Authorization", "Bearer " + freshToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody(ROTATED_PASSWORD, "An0ther!Passphrase", "An0ther!Passphrase")))
                .andReturn();

        int repeatStatus = repeat.getResponse().getStatus();
        String repeatCode = JsonPath.read(repeat.getResponse().getContentAsString(), "$.code");
        assertThat(repeatStatus).isIn(403, 409);
        assertThat(repeatCode).isIn("ROTATION_NOT_REQUIRED", "ROTATION_ALREADY_COMPLETED");

        mockMvc.perform(post(SIGN_IN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(user.getUsername(), ROTATED_PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void a2_withoutToken_returns401Unauthenticated() throws Exception {
        assertError(mockMvc.perform(post(ROTATE_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rotateBody(TEMPORARY_PASSWORD, ROTATED_PASSWORD, ROTATED_PASSWORD))),
                401, "UNAUTHENTICATED", ROTATE_PATH);
    }

    @Test
    void a2_rateLimited_returns429WithRetryAfter() throws Exception {
        User user = temporaryUser("a2-limit", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);
        int previous = rateLimitConfig.getFirstLoginMaxAttempts();
        rateLimitConfig.setFirstLoginMaxAttempts(1);
        try {
            mockMvc.perform(post(ROTATE_PATH)
                            .with(request -> { request.setRemoteAddr("10.9.0.2"); return request; })
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(rotateBody("Wrong!Passw0rd9", ROTATED_PASSWORD, ROTATED_PASSWORD)))
                    .andExpect(status().isUnauthorized());

            assertError(mockMvc.perform(post(ROTATE_PATH)
                            .with(request -> { request.setRemoteAddr("10.9.0.2"); return request; })
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(rotateBody(TEMPORARY_PASSWORD, ROTATED_PASSWORD, ROTATED_PASSWORD))),
                    429, "RATE_LIMITED", ROTATE_PATH);
        } finally {
            rateLimitConfig.setFirstLoginMaxAttempts(previous);
        }
    }

    // ---------------------------------------------------------------------------------
    // A3 — Standard login with rotated credentials
    // ---------------------------------------------------------------------------------

    @Test
    void a3_standardLoginSuccess_returnsFullSession() throws Exception {
        User user = rotatedUser("a3-ok");

        mockMvc.perform(post(SIGN_IN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(user.getUsername(), ROTATED_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.rotationRequired").value(false));
    }

    @Test
    void a3_wrongPassword_disclosesNothing() throws Exception {
        User user = rotatedUser("a3-known");

        MvcResult unknown = mockMvc.perform(post(SIGN_IN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody("ghost-" + UUID.randomUUID(), "Wrong!Passw0rd9")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn();
        MvcResult wrongPassword = mockMvc.perform(post(SIGN_IN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(user.getUsername(), "Wrong!Passw0rd9")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn();

        String unknownMessage = JsonPath.read(unknown.getResponse().getContentAsString(), "$.message");
        String wrongPasswordMessage = JsonPath.read(
                wrongPassword.getResponse().getContentAsString(), "$.message");
        assertThat(unknownMessage).isEqualTo(wrongPasswordMessage);
    }

    @Test
    void a3_nonRotatedSession_isDeniedWith403RotationRequired() throws Exception {
        User user = temporaryUser("a3-gated", false);
        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);

        assertError(mockMvc.perform(get(PROTECTED_PATH)
                        .header("Authorization", "Bearer " + token)),
                403, "ROTATION_REQUIRED", PROTECTED_PATH);

        assertThat(userRepository.findById(user.getId()).orElseThrow().isMustChangePassword()).isTrue();
    }

    @Test
    void a3_rotationPending_returnsGatedSuccessAndFilterStillEnforces403() throws Exception {
        // T107 (019; auth-contract §5.4): A3 never emits 403 ROTATION_REQUIRED.
        // A rotation-pending account that presents valid credentials receives a
        // gated 200 session (rotationRequired: true); the authoritative 403
        // gate stays enforced by the filters on every protected route.
        User user = temporaryUser("a3-pending", false);

        mockMvc.perform(post(SIGN_IN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(user.getUsername(), TEMPORARY_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.rotationRequired").value(true));

        String token = signIn(user.getUsername(), TEMPORARY_PASSWORD);
        assertError(mockMvc.perform(get(PROTECTED_PATH)
                        .header("Authorization", "Bearer " + token)),
                403, "ROTATION_REQUIRED", PROTECTED_PATH);

        assertThat(userRepository.findById(user.getId()).orElseThrow().isMustChangePassword()).isTrue();
    }

    @Test
    void a3_denialAuditRowsCarryNoUsernameSignal() throws Exception {
        // T125 (019; FR-015; auth-contract §5.6): A3 denial/validation audit
        // rows record time and source (IP) but null the presented username and
        // member reference — no account-existence signal.
        User user = rotatedUser("a3-audit");
        long before = System.currentTimeMillis();

        mockMvc.perform(post(SIGN_IN_PATH)
                        .with(request -> { request.setRemoteAddr("10.9.0.9"); return request; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(user.getUsername(), "Wrong!Passw0rd9")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        List<AuditLog> deniedRows = auditLogRepository.findAll().stream()
                .filter(a -> "AUTH_SIGN_IN".equals(a.getAction()))
                .filter(a -> "DENIED".equals(a.getOutcome()))
                .filter(a -> a.getOccurredAt() != null
                        && !a.getOccurredAt().isBefore(Instant.ofEpochMilli(before)))
                .toList();
        assertThat(deniedRows).isNotEmpty();
        for (AuditLog row : deniedRows) {
            assertThat(row.getActorUsername()).isNull();
            assertThat(row.getActorUserId()).isNull();
            assertThat(row.getResourceId()).isNull();
        }
    }

    @Test
    void a3_missingFields_returns422WithViolationList() throws Exception {
        mockMvc.perform(post(SIGN_IN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"   \",\"password\":\"\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.violations").isArray());
    }

    @Test
    void a3_rateLimited_returns429WithRetryAfter() throws Exception {
        User user = rotatedUser("a3-limit");
        int previous = rateLimitConfig.getSigninMaxAttempts();
        rateLimitConfig.setSigninMaxAttempts(1);
        try {
            mockMvc.perform(post(SIGN_IN_PATH)
                            .with(request -> { request.setRemoteAddr("10.9.0.3"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(signInBody(user.getUsername(), "Wrong!Passw0rd9")))
                    .andExpect(status().isUnauthorized());

            assertError(mockMvc.perform(post(SIGN_IN_PATH)
                            .with(request -> { request.setRemoteAddr("10.9.0.3"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(signInBody(user.getUsername(), "Wrong!Passw0rd9"))),
                    429, "RATE_LIMITED", SIGN_IN_PATH);
        } finally {
            rateLimitConfig.setSigninMaxAttempts(previous);
        }
    }

    // ---------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------

    private ResultActions assertError(ResultActions actions, int status, String code, String path)
            throws Exception {
        actions.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value(path))
                .andExpect(jsonPath("$.correlationId", not(emptyOrNullString())))
                .andExpect(jsonPath("$.timestamp").exists());
        if (status == 429) {
            actions.andExpect(header().exists("Retry-After"));
        }
        return actions;
    }

    private String firstLoginBody(String username, String temporaryPassword) {
        return "{\"username\":\"" + username + "\",\"temporaryPassword\":\"" + temporaryPassword + "\"}";
    }

    private String signInBody(String username, String password) {
        return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }

    private String rotateBody(String current, String next, String confirm) {
        return "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next
                + "\",\"confirmPassword\":\"" + confirm + "\"}";
    }

    private String signIn(String username, String password) throws Exception {
        String body = mockMvc.perform(post(SIGN_IN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(username, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private User temporaryUser(String prefix, boolean expired) {
        String username = unique(prefix);
        Role memberRole = roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow();
        Instant expiry = expired ? Instant.now().minusSeconds(3_600) : Instant.now().plusSeconds(86_400);
        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode(TEMPORARY_PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(expiry)
                .passwordIssuedAt(Instant.now().minusSeconds(60))
                .permissionEpoch(0L)
                .credentialStateVersion(1L)
                .roles(new HashSet<>(Set.of(memberRole)))
                .build();
        return userRepository.save(user);
    }

    private User rotatedUser(String prefix) {
        String username = unique(prefix);
        Role memberRole = roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow();
        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode(ROTATED_PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false)
                .permissionEpoch(0L)
                .credentialStateVersion(2L)
                .roles(new HashSet<>(Set.of(memberRole)))
                .build();
        return userRepository.save(user);
    }

    private void ensureRole(ERole name, Set<String> permissionKeys) {
        Set<Permission> permissions = new HashSet<>();
        for (String key : permissionKeys) {
            permissions.add(permissionRepository.findByKey(key).orElseGet(() -> permissionRepository.save(
                    Permission.builder().name(key.toLowerCase()).key(key)
                            .resource(key.split(":")[0]).action(key.split(":")[1]).build())));
        }
        Role role = roleRepository.findByName(name).orElseGet(() -> roleRepository.save(
                Role.builder().name(name).displayName(name.name()).permissions(new HashSet<>()).build()));
        role.setPermissions(permissions);
        roleRepository.save(role);
    }
}
