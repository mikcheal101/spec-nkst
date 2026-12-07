package com.mikkytrionze.auth.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.application.service.CanonicalUsernameResolver;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.MemberUserLink;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.infrastructure.security.InternalServiceTokenFilter;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import com.mikkytrionze.role.application.dto.ERole;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * D2/T027-T028 — every operation and documented status code in
 * {@code contracts/identity-credentials.openapi.yaml}, plus the internal-token matrix.
 *
 * <p>The shared error envelope in this service is
 * {@code {timestamp,status,error,code,message,path,correlationId,details}}; the stable
 * machine code is {@code code} while {@code error} is the HTTP reason phrase. Every
 * denial asserts both the status and the stable code, and every {@code 429} asserts the
 * {@code Retry-After} header.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "auth.ratelimit.store=local",
        "auth.internal.service-token=contract-test-token",
        "auth.ratelimit.signin.max-attempts=50",
        "auth.ratelimit.refresh.max-requests=50",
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
class IdentityCredentialsContractTest {

    private static final String INTERNAL_TOKEN = "contract-test-token";
    private static final String PASSWORD = "Contract!Passw0rd1";
    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired PermissionRepository permissionRepository;
    @Autowired MemberUserLinkRepository memberUserLinkRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtUtil jwtUtil;
    @Autowired RateLimitConfig rateLimitConfig;
    @MockitoSpyBean CanonicalUsernameResolver canonicalUsernameResolver;

    @BeforeEach
    void ensureBaselineRoles() {
        TestInfraConfig.reset();
        ensureRole(ERole.MEMBER_UNBAPTISED, Set.of());
        ensureRole(ERole.CHURCH_ADMIN, Set.of("MEMBERS:CREATE", "MEMBERS:UPDATE", "MEMBERS:READ"));
        ensureRole(ERole.SUPER_ADMIN, Set.of("MEMBERS:CREATE", "MEMBERS:UPDATE", "MEMBERS:READ",
                "SETTINGS:CREATE", "SETTINGS:UPDATE", "SETTINGS:READ"));
    }

    // ---------------------------------------------------------------------------------
    // POST /api/v1/auth/sign-in
    // ---------------------------------------------------------------------------------

    @Test
    void signIn_returns200WithSecurityStateAndTokens() throws Exception {
        String username = createUser("signin-ok", false, null);

        mockMvc.perform(post("/api/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(username, PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.securityState.mustChangePassword").value(false))
                .andExpect(jsonPath("$.securityState.credentialState").value("ACTIVE"))
                .andExpect(jsonPath("$.securityState.credentialEpoch").exists());
    }

    @Test
    void signIn_invalidCredentialsReturns401WithSharedEnvelope() throws Exception {
        String username = createUser("signin-bad", false, null);

        assertError(mockMvc.perform(post("/api/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(username, "wrong-password"))),
                401, "INVALID_CREDENTIALS", "/api/v1/auth/sign-in");
    }

    @Test
    void signIn_rateLimitedReturns429WithRetryAfter() throws Exception {
        String username = createUser("signin-limit", false, null);
        int previous = rateLimitConfig.getSigninMaxAttempts();
        rateLimitConfig.setSigninMaxAttempts(1);
        try {
            mockMvc.perform(post("/api/v1/auth/sign-in")
                            .with(request -> { request.setRemoteAddr("10.8.0.1"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(signInBody(username, "wrong")))
                    .andExpect(status().isUnauthorized());

            assertError(mockMvc.perform(post("/api/v1/auth/sign-in")
                            .with(request -> { request.setRemoteAddr("10.8.0.1"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(signInBody(username, "wrong"))),
                    429, "RATE_LIMITED", "/api/v1/auth/sign-in");
        } finally {
            rateLimitConfig.setSigninMaxAttempts(previous);
        }
    }

    // ---------------------------------------------------------------------------------
    // POST /api/v1/auth/refresh
    // ---------------------------------------------------------------------------------

    @Test
    void refresh_rotatesAValidToken() throws Exception {
        String username = createUser("refresh-ok", false, null);
        String refreshToken = signIn(username);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.securityState.credentialState").value("ACTIVE"));
    }

    @Test
    void refresh_rejectsUnknownTokenWith401() throws Exception {
        // T094 (019; FR-015): unknown refresh tokens share the exact
        // non-disclosing 401 INVALID_CREDENTIALS shape as every other refresh
        // denial — the wire response never distinguishes unknown, reused, or
        // expired tokens.
        assertError(mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"not-a-token\"}")),
                401, "INVALID_CREDENTIALS", "/api/v1/auth/refresh");
    }

    @Test
    void refresh_rateLimitedReturns429WithRetryAfter() throws Exception {
        // T089 (019; FR-012): refresh runs through the 019 member limiter,
        // so it consumes the sign-in budget (principal "refresh:<source>"
        // plus source buckets) — never the fail-open common refresh budget.
        int previous = rateLimitConfig.getSigninMaxAttempts();
        rateLimitConfig.setSigninMaxAttempts(1);
        try {
            mockMvc.perform(post("/api/v1/auth/refresh")
                            .with(request -> { request.setRemoteAddr("10.8.0.2"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"refreshToken\":\"bad\"}"))
                    .andExpect(status().isUnauthorized());

            assertError(mockMvc.perform(post("/api/v1/auth/refresh")
                            .with(request -> { request.setRemoteAddr("10.8.0.2"); return request; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"refreshToken\":\"bad\"}")),
                    429, "RATE_LIMITED", "/api/v1/auth/refresh");
        } finally {
            rateLimitConfig.setSigninMaxAttempts(previous);
        }
    }

    // ---------------------------------------------------------------------------------
    // POST /api/v1/auth/first-login/change-password
    // ---------------------------------------------------------------------------------

    @Test
    void firstLogin_rotatesWithoutStepUp() throws Exception {
        User user = temporaryUser("first-ok");

        mockMvc.perform(post("/api/v1/auth/first-login/change-password")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody(PASSWORD, "N3w!SecurePassphrase", "N3w!SecurePassphrase")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rotationRequired").value(false))
                .andExpect(jsonPath("$.credentialState").value("ACTIVE"));
    }

    @Test
    void firstLogin_policyViolationReturns400WithViolations() throws Exception {
        User user = temporaryUser("first-weak");

        mockMvc.perform(post("/api/v1/auth/first-login/change-password")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody(PASSWORD, "short", "short")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.violations").isArray())
                .andExpect(jsonPath("$.details.violations[0].code").exists());
    }

    @Test
    void firstLogin_wrongCurrentReturns401() throws Exception {
        User user = temporaryUser("first-wrong");

        assertError(mockMvc.perform(post("/api/v1/auth/first-login/change-password")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody("wrong-current", "N3w!SecurePassphrase", "N3w!SecurePassphrase"))),
                401, "INVALID_CREDENTIALS", "/api/v1/auth/first-login/change-password");
    }

    @Test
    void firstLogin_whenRotationIsNotRequiredReturns403() throws Exception {
        User user = steadyUser("first-not-gated");

        assertError(mockMvc.perform(post("/api/v1/auth/first-login/change-password")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(firstLoginBody(PASSWORD, "N3w!SecurePassphrase", "N3w!SecurePassphrase"))),
                403, "ROTATION_NOT_REQUIRED", "/api/v1/auth/first-login/change-password");
    }

    @Test
    void firstLogin_rateLimitedReturns429WithRetryAfter() throws Exception {
        User user = temporaryUser("first-limit");
        int previous = rateLimitConfig.getFirstLoginMaxAttempts();
        rateLimitConfig.setFirstLoginMaxAttempts(1);
        try {
            mockMvc.perform(post("/api/v1/auth/first-login/change-password")
                            .with(request -> { request.setRemoteAddr("10.8.0.3"); return request; })
                            .header("Authorization", bearer(user))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(firstLoginBody("wrong", "N3w!SecurePassphrase", "N3w!SecurePassphrase")))
                    .andExpect(status().isUnauthorized());

            assertError(mockMvc.perform(post("/api/v1/auth/first-login/change-password")
                            .with(request -> { request.setRemoteAddr("10.8.0.3"); return request; })
                            .header("Authorization", bearer(user))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(firstLoginBody(PASSWORD, "N3w!SecurePassphrase", "N3w!SecurePassphrase"))),
                    429, "RATE_LIMITED", "/api/v1/auth/first-login/change-password");
        } finally {
            rateLimitConfig.setFirstLoginMaxAttempts(previous);
        }
    }

    // ---------------------------------------------------------------------------------
    // /api/v1/auth/onboarding
    // ---------------------------------------------------------------------------------

    @Test
    void onboardingStatus_returns200ForTheCaller() throws Exception {
        User user = profileGatedUser("onboarding-status");

        mockMvc.perform(get("/api/v1/auth/onboarding/status")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingRequired").value(true))
                .andExpect(jsonPath("$.profileRequired").value(true))
                .andExpect(jsonPath("$.missing[0]").value("PROFILE"));
    }

    @Test
    void onboardingStatus_withoutTokenReturns401() throws Exception {
        assertError(mockMvc.perform(get("/api/v1/auth/onboarding/status")),
                401, "UNAUTHENTICATED", "/api/v1/auth/onboarding/status");
    }

    @Test
    void onboardingProfile_returns200WithRecomputedStatus() throws Exception {
        User user = profileGatedUser("onboarding-save");

        mockMvc.perform(put("/api/v1/auth/onboarding/profile")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Ada Operator\",\"email\":\"ada@example.org\",\"phoneNumber\":\"+234 801 234 5678\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingRequired").value(false))
                .andExpect(jsonPath("$.profileRequired").value(false))
                .andExpect(jsonPath("$.fullName").value("Ada Operator"));
    }

    @Test
    void onboardingProfile_invalidFieldsReturn400() throws Exception {
        User user = profileGatedUser("onboarding-invalid");

        assertError(mockMvc.perform(put("/api/v1/auth/onboarding/profile")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\",\"email\":\"not-an-email\",\"phoneNumber\":\"12ab\"}")),
                400, "VALIDATION_ERROR", "/api/v1/auth/onboarding/profile");
    }

    @Test
    void onboardingProfile_withoutTokenReturns401() throws Exception {
        assertError(mockMvc.perform(put("/api/v1/auth/onboarding/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Ada\",\"email\":\"ada@example.org\",\"phoneNumber\":\"08012345678\"}")),
                401, "UNAUTHENTICATED", "/api/v1/auth/onboarding/profile");
    }

    @Test
    void onboardingProfile_conflictReturns409WithoutDisclosure() throws Exception {
        User user = profileGatedUser("onboarding-conflict");
        createUser("onboarding-other", false, "taken@example.org");

        assertError(mockMvc.perform(put("/api/v1/auth/onboarding/profile")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Ada\",\"email\":\"taken@example.org\",\"phoneNumber\":\"08012345678\"}")),
                409, "EMAIL_ALREADY_EXISTS", "/api/v1/auth/onboarding/profile");
    }

    // ---------------------------------------------------------------------------------
    // POST /api/v1/users and credential reset
    // ---------------------------------------------------------------------------------

    @Test
    void provisionUser_returns200AndNeverAcceptsACallerPassword() throws Exception {
        User actor = superAdminUser("users-provision");

        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"provisioned-" + SEQUENCE.incrementAndGet() + "\","
                                + "\"password\":\"caller-supplied\",\"roles\":[\"MEMBER_UNBAPTISED\"],\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.oneTimePassword", not(emptyOrNullString())))
                .andExpect(jsonPath("$.credentialStatus").value("ISSUED"));
    }

    @Test
    void provisionUser_invalidRequestReturns400() throws Exception {
        User actor = superAdminUser("users-invalid");

        assertError(mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"  \",\"roles\":[\"MEMBER_UNBAPTISED\"]}")),
                400, "VALIDATION_ERROR", "/api/v1/users");
    }

    @Test
    void provisionUser_withoutTokenReturns401() throws Exception {
        assertError(mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"no-token\",\"roles\":[\"MEMBER_UNBAPTISED\"]}")),
                401, "AUTH_UNAUTHORIZED", "/api/v1/users");
    }

    @Test
    void provisionUser_withoutPermissionReturns403() throws Exception {
        User actor = steadyUser("users-forbidden");

        assertError(mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"forbidden\",\"roles\":[\"MEMBER_UNBAPTISED\"]}")),
                403, "AUTHZ_FORBIDDEN", "/api/v1/users");
    }

    @Test
    void provisionUser_duplicateUsernameReturns409() throws Exception {
        User actor = superAdminUser("users-duplicate");
        String existing = createUser("users-existing", false, null);

        assertError(mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + existing + "\",\"roles\":[\"MEMBER_UNBAPTISED\"]}")),
                409, "USERNAME_ALREADY_EXISTS", "/api/v1/users");
    }

    @Test
    void resetCredential_returns200WithOneTimePassword() throws Exception {
        User actor = superAdminUser("reset-ok");
        User target = steadyUser("reset-target");

        mockMvc.perform(post("/api/v1/users/" + target.getId() + "/credential/reset")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.temporaryPassword", not(emptyOrNullString())))
                .andExpect(jsonPath("$.credentialStatus").value("ISSUED"));
    }

    @Test
    void resetCredential_withoutTokenReturns401() throws Exception {
        User target = steadyUser("reset-no-token");

        assertError(mockMvc.perform(post("/api/v1/users/" + target.getId() + "/credential/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                401, "AUTH_UNAUTHORIZED", "/api/v1/users/" + target.getId() + "/credential/reset");
    }

    @Test
    void resetCredential_withoutPermissionReturns403() throws Exception {
        User actor = steadyUser("reset-forbidden");
        User target = steadyUser("reset-forbidden-target");

        assertError(mockMvc.perform(post("/api/v1/users/" + target.getId() + "/credential/reset")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                403, "AUTHZ_FORBIDDEN", "/api/v1/users/" + target.getId() + "/credential/reset");
    }

    @Test
    void resetCredential_churchAdminCannotResetRootSuperAdmin() throws Exception {
        User actor = privilegedUser("reset-root-actor");
        User root = userRepository.save(User.builder()
                .username(unique("reset-root-target"))
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .rootSuperAdmin(true)
                .permissionEpoch(0L)
                .credentialStateVersion(0L)
                .roles(new HashSet<>(Set.of(roleRepository.findByName(ERole.SUPER_ADMIN).orElseThrow())))
                .build());

        assertError(mockMvc.perform(post("/api/v1/users/" + root.getId() + "/credential/reset")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                403, "ROOT_SUPER_ADMIN_IMMUTABLE", "/api/v1/users/" + root.getId() + "/credential/reset");
    }

    @Test
    void resetCredential_churchAdminCannotResetAnotherAccount() throws Exception {
        User actor = privilegedUser("reset-cross-actor");
        User target = steadyUser("reset-cross-target");

        assertError(mockMvc.perform(post("/api/v1/users/" + target.getId() + "/credential/reset")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                403, "AUTH_FORBIDDEN", "/api/v1/users/" + target.getId() + "/credential/reset");
    }

    @Test
    void resetCredential_churchAdminCanResetOwnCredential() throws Exception {
        User actor = privilegedUser("reset-self");

        mockMvc.perform(post("/api/v1/users/" + actor.getId() + "/credential/reset")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.temporaryPassword", not(emptyOrNullString())))
                .andExpect(jsonPath("$.credentialStatus").value("ISSUED"));
    }

    @Test
    void resetCredential_superAdminCannotResetRootSuperAdmin() throws Exception {
        User actor = superAdminUser("reset-root-super-actor");
        User root = userRepository.save(User.builder()
                .username(unique("reset-root-super-target"))
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .rootSuperAdmin(true)
                .permissionEpoch(0L)
                .credentialStateVersion(0L)
                .roles(new HashSet<>(Set.of(roleRepository.findByName(ERole.SUPER_ADMIN).orElseThrow())))
                .build());

        assertError(mockMvc.perform(post("/api/v1/users/" + root.getId() + "/credential/reset")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                403, "ROOT_SUPER_ADMIN_IMMUTABLE", "/api/v1/users/" + root.getId() + "/credential/reset");
    }

    @Test
    void resetCredential_superAdminTargetRequiresStepUpEvenForSuperAdminActor() throws Exception {
        User actor = superAdminUser("reset-secondary-actor");
        User secondary = userRepository.save(User.builder()
                .username(unique("reset-secondary-target"))
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .rootSuperAdmin(false)
                .permissionEpoch(0L)
                .credentialStateVersion(0L)
                .roles(new HashSet<>(Set.of(roleRepository.findByName(ERole.SUPER_ADMIN).orElseThrow())))
                .build());

        assertError(mockMvc.perform(post("/api/v1/users/" + secondary.getId() + "/credential/reset")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                403, "STEP_UP_REQUIRED", "/api/v1/users/" + secondary.getId() + "/credential/reset");
    }

    @Test
    void resetCredential_missingTargetReturns404() throws Exception {
        User actor = superAdminUser("reset-missing");

        assertError(mockMvc.perform(post("/api/v1/users/99999999/credential/reset")
                        .header("Authorization", bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")),
                404, "USER_NOT_FOUND", "/api/v1/users/99999999/credential/reset");
    }

    @Test
    void resetCredential_rateLimitedReturns429WithRetryAfter() throws Exception {
        User actor = superAdminUser("reset-limit");
        User target = steadyUser("reset-limit-target");
        int previous = rateLimitConfig.getCredentialResetMaxRequests();
        rateLimitConfig.setCredentialResetMaxRequests(1);
        try {
            mockMvc.perform(post("/api/v1/users/" + target.getId() + "/credential/reset")
                            .header("Authorization", bearer(actor))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk());

            assertError(mockMvc.perform(post("/api/v1/users/" + target.getId() + "/credential/reset")
                            .header("Authorization", bearer(actor))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}")),
                    429, "RATE_LIMITED", "/api/v1/users/" + target.getId() + "/credential/reset");
        } finally {
            rateLimitConfig.setCredentialResetMaxRequests(previous);
        }
    }

    // ---------------------------------------------------------------------------------
    // Internal provisioning and relink
    // ---------------------------------------------------------------------------------

    @Test
    void internalProvision_createsAccountAndReturnsPlaintextExactlyOnce() throws Exception {
        String username = unique("internal-new");

        mockMvc.perform(post("/internal/v1/credentials/provision")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(internalProvisionBody(7001L, username)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.temporaryPassword", not(emptyOrNullString())))
                .andExpect(jsonPath("$.replayed").value(false))
                .andExpect(jsonPath("$.credentialStatus").value("ISSUED"));

        mockMvc.perform(post("/internal/v1/credentials/provision")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(internalProvisionBody(7001L, username)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.temporaryPassword").doesNotExist())
                .andExpect(jsonPath("$.replayed").value(true));
    }

    @Test
    void internalProvision_completesACredentialLessAccountOnce() throws Exception {
        String username = unique("internal-legacy");
        userRepository.save(User.builder()
                .username(username).password("").accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L).credentialStateVersion(0L).build());

        mockMvc.perform(post("/internal/v1/credentials/provision")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(internalProvisionBody(7002L, username)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.temporaryPassword", not(emptyOrNullString())))
                .andExpect(jsonPath("$.replayed").value(false));
    }

    @Test
    void internalProvision_differentMemberCollidingOnUsernameReturns409() throws Exception {
        String username = unique("internal-collision");
        mockMvc.perform(post("/internal/v1/credentials/provision")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(internalProvisionBody(7101L, username)))
                .andExpect(status().isOk());
        User existing = userRepository.findByUsername(username).orElseThrow();
        memberUserLinkRepository.save(MemberUserLink.builder()
                .memberId(7101L).userId(existing.getId()).linkedAt(Instant.now()).build());

        assertError(mockMvc.perform(post("/internal/v1/credentials/provision")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(internalProvisionBody(7102L, username))),
                409, "IDENTITY_CONFLICT", "/internal/v1/credentials/provision");

        assertThat(userRepository.findByUsername(username).orElseThrow().getTemporaryPasswordExpiresAt())
                .isEqualTo(existing.getTemporaryPasswordExpiresAt());
    }

    @Test
    void internalProvision_invalidRequestReturns400() throws Exception {
        assertError(mockMvc.perform(post("/internal/v1/credentials/provision")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":null,\"username\":\"\",\"roles\":[]}")),
                400, "VALIDATION_ERROR", "/internal/v1/credentials/provision");
    }

    @Test
    void internalProvision_inactiveIdentityReturns409() throws Exception {
        String username = unique("internal-disabled");
        userRepository.save(User.builder()
                .username(username).password("").accountStatus(AccountStatus.DISABLED)
                .permissionEpoch(0L).credentialStateVersion(0L).build());

        assertError(mockMvc.perform(post("/internal/v1/credentials/provision")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(internalProvisionBody(7003L, username))),
                409, "IDENTITY_CONFLICT", "/internal/v1/credentials/provision");
    }

    @Test
    void internalProvision_unavailableDependencyReturns503() throws Exception {
        String username = unique("internal-unavailable");
        doThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CREDENTIAL_PROVISIONING_FAILED",
                "Provisioning is temporarily unavailable"))
                .when(canonicalUsernameResolver).resolve(username);

        assertError(mockMvc.perform(post("/internal/v1/credentials/provision")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(internalProvisionBody(7004L, username))),
                503, "CREDENTIAL_PROVISIONING_FAILED", "/internal/v1/credentials/provision");
    }

    @Test
    void internalProvision_rejectsEveryMissingOrWrongTokenWithoutWrites() throws Exception {
        long usersBefore = userRepository.count();
        String username = unique("internal-denied");

        mockMvc.perform(post("/internal/v1/credentials/provision")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(internalProvisionBody(7005L, username)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value("/internal/v1/credentials/provision"));

        mockMvc.perform(post("/internal/v1/credentials/provision")
                        .header(InternalServiceTokenFilter.HEADER, "wrong-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(internalProvisionBody(7005L, username)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

        assertThat(userRepository.count()).isEqualTo(usersBefore);
    }

    @Test
    void internalProvision_blankConfiguredTokenFailsClosed() throws Exception {
        InternalServiceTokenFilter blank = new InternalServiceTokenFilter("");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/v1/credentials/provision");
        request.addHeader(InternalServiceTokenFilter.HEADER, "");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        blank.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).isNull();
        assertThat(response.getContentAsString()).contains("AUTH_UNAUTHORIZED");
    }

    @Test
    void internalRoutesAreNotReachableThroughTheBrowserApiPrefix() throws Exception {
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(INTERNAL_TOKEN);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/members");
        request.addHeader(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        // The service token is scoped to /internal/**; a browser-shaped /api/v1 request
        // must pass through the normal bearer-token chain instead of becoming trusted.
        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void internalRelink_publishesIdempotentlyAndReturns404UntilTheAccountExists() throws Exception {
        String username = unique("internal-relink");

        assertError(mockMvc.perform(post("/internal/v1/credentials/relink")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":9001,\"username\":\"" + username + "\"}")),
                404, "IDENTITY_NOT_FOUND", "/internal/v1/credentials/relink");

        createUserWithName(username, false, null);
        // Relink only resumes an identity provisioned for this exact member; an unrelated
        // pre-existing account needs out-of-band ownership verification.
        User relinkAccount = userRepository.findByUsername(username).orElseThrow();
        relinkAccount.setProvisionedMemberId(9001L);
        userRepository.save(relinkAccount);

        mockMvc.perform(post("/internal/v1/credentials/relink")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":9001,\"username\":\"" + username + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberId").value(9001))
                .andExpect(jsonPath("$.linked").value(true))
                .andExpect(jsonPath("$.replayed").value(false));

        mockMvc.perform(post("/internal/v1/credentials/relink")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":9001,\"username\":\"" + username + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.replayed").value(true));

        List<MemberUserLink> links = memberUserLinkRepository.findAll().stream()
                .filter(link -> link.getMemberId().equals(9001L)).toList();
        assertThat(links).hasSize(1);
    }

    @Test
    void internalRelink_invalidRequestAndUnavailableDependencyAreMapped() throws Exception {
        assertError(mockMvc.perform(post("/internal/v1/credentials/relink")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":null,\"username\":\"\"}")),
                400, "VALIDATION_ERROR", "/internal/v1/credentials/relink");

        String username = unique("relink-unavailable");
        doThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CREDENTIAL_PROVISIONING_FAILED",
                "Relink is temporarily unavailable"))
                .when(canonicalUsernameResolver).resolve(username);

        assertError(mockMvc.perform(post("/internal/v1/credentials/relink")
                        .header(InternalServiceTokenFilter.HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberId\":9002,\"username\":\"" + username + "\"}")),
                503, "CREDENTIAL_PROVISIONING_FAILED", "/internal/v1/credentials/relink");
    }

    // ---------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------

    private org.springframework.test.web.servlet.ResultActions assertError(
            org.springframework.test.web.servlet.ResultActions actions, int status, String code, String path)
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

    private String signInBody(String username, String password) {
        return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }

    private String firstLoginBody(String current, String next, String confirm) {
        return "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next
                + "\",\"confirmPassword\":\"" + confirm + "\"}";
    }

    private String internalProvisionBody(Long memberId, String username) {
        return "{\"memberId\":" + memberId + ",\"username\":\"" + username
                + "\",\"roles\":[\"MEMBER_UNBAPTISED\"]}";
    }

    private String signIn(String username) throws Exception {
        var result = mockMvc.perform(post("/api/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(signInBody(username, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        String marker = "\"refreshToken\":\"";
        int start = body.indexOf(marker) + marker.length();
        return body.substring(start, body.indexOf('"', start));
    }

    private String bearer(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", user.getId());
        claims.put("perm_epoch", user.getPermissionEpoch());
        claims.put("must_change_password", user.isMustChangePassword());
        claims.put("onboarding_required", user.isMustChangePassword()
                || (user.isProfileRequired() && !profileComplete(user)));
        claims.put("onboarding_missing", missing(user));
        claims.put("cred_state", user.isMustChangePassword() ? "TEMPORARY"
                : temporaryCredentialExpired(user) ? "EXPIRED" : "ACTIVE");
        claims.put("cred_epoch", user.getCredentialStateVersion());
        claims.put("sec_state_v", SecurityState.SECURITY_STATE_VERSION);
        return "Bearer " + jwtUtil.generateToken(user.getUsername(), 3_600_000L, "access", claims);
    }

    private List<String> missing(User user) {
        List<String> missing = new java.util.ArrayList<>();
        if (user.isMustChangePassword()) missing.add("PASSWORD");
        if (user.isProfileRequired() && !profileComplete(user)) missing.add("PROFILE");
        return missing;
    }

    private boolean profileComplete(User user) {
        return notBlank(user.getFullName()) && notBlank(user.getEmail()) && notBlank(user.getPhoneNumber());
    }

    private boolean temporaryCredentialExpired(User user) {
        return user.getTemporaryPasswordExpiresAt() != null
                && user.getTemporaryPasswordExpiresAt().isBefore(Instant.now());
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private String createUser(String prefix, boolean temporary, String email) {
        return createUserWithName(unique(prefix), temporary, email);
    }

    private String createUserWithName(String username, boolean temporary, String email) {
        Role memberRole = roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow();
        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .credentialStateVersion(temporary ? 1L : 0L)
                .email(email)
                .roles(new HashSet<>(Set.of(memberRole)))
                .build();
        if (temporary) {
            user.setMustChangePassword(true);
            user.setTemporaryPasswordExpiresAt(Instant.now().plusSeconds(86_400));
            user.setPasswordIssuedAt(Instant.now());
        }
        userRepository.save(user);
        return username;
    }

    private User steadyUser(String prefix) {
        String username = unique(prefix);
        Role memberRole = roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow();
        return userRepository.save(User.builder()
                .username(username)
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .credentialStateVersion(0L)
                .roles(new HashSet<>(Set.of(memberRole)))
                .build());
    }

    private User temporaryUser(String prefix) {
        String username = unique(prefix);
        Role memberRole = roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow();
        return userRepository.save(User.builder()
                .username(username)
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plusSeconds(86_400))
                .passwordIssuedAt(Instant.now())
                .permissionEpoch(0L)
                .credentialStateVersion(1L)
                .roles(new HashSet<>(Set.of(memberRole)))
                .build());
    }

    private User profileGatedUser(String prefix) {
        String username = unique(prefix);
        Role memberRole = roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow();
        return userRepository.save(User.builder()
                .username(username)
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .profileRequired(true)
                .permissionEpoch(0L)
                .credentialStateVersion(0L)
                .roles(new HashSet<>(Set.of(memberRole)))
                .build());
    }

    private User privilegedUser(String prefix) {
        String username = unique(prefix);
        Role adminRole = roleRepository.findByName(ERole.CHURCH_ADMIN).orElseThrow();
        return userRepository.save(User.builder()
                .username(username)
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .credentialStateVersion(0L)
                .roles(new HashSet<>(Set.of(adminRole)))
                .build());
    }

    private User superAdminUser(String prefix) {
        String username = unique(prefix);
        Role superRole = roleRepository.findByName(ERole.SUPER_ADMIN).orElseThrow();
        Set<Permission> direct = new HashSet<>();
        for (String key : List.of("MEMBERS:UPDATE", "MEMBERS:READ", "MEMBERS:CREATE",
                "SETTINGS:UPDATE", "SETTINGS:READ", "SETTINGS:CREATE")) {
            permissionRepository.findByKey(key).ifPresent(direct::add);
        }
        return userRepository.save(User.builder()
                .username(username)
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .credentialStateVersion(0L)
                .roles(new HashSet<>(Set.of(superRole)))
                .permissions(direct)
                .build());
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
