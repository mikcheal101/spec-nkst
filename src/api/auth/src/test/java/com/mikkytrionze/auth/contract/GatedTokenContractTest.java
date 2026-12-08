package com.mikkytrionze.auth.contract;

import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.domain.service.TokenBlacklistService;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import com.mikkytrionze.role.application.dto.ERole;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T029 — the B1 unknown-state matrix from {@code data-model.md} §5 applied to every
 * protected {@code auth} route.
 *
 * <p>{@code AuthTokenFilter} owns authenticity and claim shape (401
 * {@code AUTH_TOKEN_REVOKED}/{@code AUTH_TOKEN_STALE}); {@code SecurityStateFilter} owns
 * the authoritative DB gate (rotation-incomplete: 403 {@code ROTATION_REQUIRED};
 * profile-only or undeterminable: 403 {@code AUTH_SECURITY_STATE_REQUIRED}) and account
 * eligibility (401 {@code AUTH_ACCOUNT_NOT_ELIGIBLE}). The protected route used here,
 * {@code GET /api/v1/me/permissions}, is not allow-listed while gated and has no method
 * security, so every assertion observes the filters rather than an authorization helper.</p>
 *
 * <p>T099 (019 residual) scope note: {@code 403 ROTATION_REQUIRED} is the sole
 * 019-mobile-facing gate (auth-contract &sect;2.3; the mobile client matches only
 * {@code status 403 + code ROTATION_REQUIRED}). The {@code AUTH_*} codes asserted below
 * are explicitly scoped as pre-019 admin/legacy surfaces (011 identity-credentials
 * contract) and are retained unchanged under the additive-only rule — the 019 mobile
 * client treats them fail-closed and never navigates on them.</p>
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
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestInfraConfig.class)
class GatedTokenContractTest {

    private static final String PROTECTED = "/api/v1/me/permissions";
    private static final String PASSWORD = "Contract!Passw0rd1";
    private static final String ROTATED_PASSWORD = "Rotated!Passw0rd9";
    private static final java.util.concurrent.atomic.AtomicInteger PHONE_SEQUENCE =
            new java.util.concurrent.atomic.AtomicInteger();
    private static final List<String> REQUIRED_CLAIMS = List.of(
            SecurityState.CLAIM_MUST_CHANGE_PASSWORD,
            SecurityState.CLAIM_ONBOARDING_REQUIRED,
            SecurityState.CLAIM_ONBOARDING_MISSING,
            SecurityState.CLAIM_CREDENTIAL_STATE,
            SecurityState.CLAIM_CREDENTIAL_EPOCH,
            SecurityState.CLAIM_SECURITY_STATE_VERSION);

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired PermissionRepository permissionRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtUtil jwtUtil;
    @MockitoSpyBean TokenBlacklistService tokenBlacklistService;
    @MockitoSpyBean CredentialLifecycleService credentialLifecycleService;

    @BeforeEach
    void ensureBaselineRoles() {
        TestInfraConfig.reset();
        ensureRole(ERole.MEMBER_UNBAPTISED, Set.of());
    }

    // ---------------------------------------------------------------------------------
    // 401 legacy token-integrity signals (T099: pre-019 scope; 019 mobile treats any
    // filter 401 as session-expiry — only 403 ROTATION_REQUIRED steers navigation).
    // 401 AUTH_UNAUTHORIZED / AUTH_TOKEN_REVOKED / AUTH_TOKEN_STALE
    // ---------------------------------------------------------------------------------

    @Test
    void noToken_returns401AuthUnauthorized() throws Exception {
        assertError(mockMvc.perform(get(PROTECTED)), 401, "AUTH_UNAUTHORIZED", PROTECTED);
    }

    @Test
    void invalidToken_returns401AuthTokenRevoked() throws Exception {
        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", "Bearer not-a-jwt")),
                401, "AUTH_TOKEN_REVOKED", PROTECTED);
    }

    @Test
    void expiredToken_returns401AuthTokenRevoked() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, false);
        String expired = "Bearer " + jwtUtil.generateToken(
                user.getUsername(), -60_000L, "access", standardClaims(user));

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", expired)),
                401, "AUTH_TOKEN_REVOKED", PROTECTED);
    }

    @Test
    void revokedToken_returns401AuthTokenRevoked() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, false);
        doReturn(true).when(tokenBlacklistService).isBlacklisted(anyString());
        try {
            assertError(mockMvc.perform(get(PROTECTED).header("Authorization", bearer(user))),
                    401, "AUTH_TOKEN_REVOKED", PROTECTED);
        } finally {
            reset(tokenBlacklistService);
        }
    }

    @Test
    void staleCredentialEpoch_returns401AuthTokenStale() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, true, false);
        String token = bearer(user, claims -> claims.put(SecurityState.CLAIM_CREDENTIAL_EPOCH, 0L));

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", token)),
                401, "AUTH_TOKEN_STALE", PROTECTED);
    }

    @Test
    void missingSecurityStateVersion_returns401AuthTokenStale() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, false);
        String token = bearer(user, claims -> claims.remove(SecurityState.CLAIM_SECURITY_STATE_VERSION));

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", token)),
                401, "AUTH_TOKEN_STALE", PROTECTED);
    }

    @Test
    void unsupportedSecurityStateVersion_returns401AuthTokenStale() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, false);
        String token = bearer(user, claims -> claims.put(SecurityState.CLAIM_SECURITY_STATE_VERSION, 2L));

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", token)),
                401, "AUTH_TOKEN_STALE", PROTECTED);
    }

    @Test
    void everyMissingSecurityClaim_returns401AuthTokenStale() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, false);
        for (String claim : REQUIRED_CLAIMS) {
            String token = bearer(user, claims -> claims.remove(claim));
            assertError(mockMvc.perform(get(PROTECTED).header("Authorization", token)),
                    401, "AUTH_TOKEN_STALE", PROTECTED);
        }
    }

    @Test
    void malformedSecurityClaims_return401AuthTokenStale() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, false);

        List<Map.Entry<String, Object>> malformed = List.of(
                Map.entry(SecurityState.CLAIM_MUST_CHANGE_PASSWORD, "true"),
                Map.entry(SecurityState.CLAIM_ONBOARDING_REQUIRED, "false"),
                Map.entry(SecurityState.CLAIM_ONBOARDING_MISSING, "PASSWORD"),
                Map.entry(SecurityState.CLAIM_CREDENTIAL_EPOCH, "0"),
                Map.entry(SecurityState.CLAIM_CREDENTIAL_STATE, "UNKNOWN"),
                Map.entry(SecurityState.CLAIM_SECURITY_STATE_VERSION, "1"));

        for (Map.Entry<String, Object> entry : malformed) {
            String token = bearer(user, claims -> claims.put(entry.getKey(), entry.getValue()));
            assertError(mockMvc.perform(get(PROTECTED).header("Authorization", token)),
                    401, "AUTH_TOKEN_STALE", PROTECTED);
        }
    }

    @Test
    void unknownOnboardingRequirement_returns401AuthTokenStale() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, false);
        String token = bearer(user, claims ->
                claims.put(SecurityState.CLAIM_ONBOARDING_MISSING, List.of("EMAIL")));

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", token)),
                401, "AUTH_TOKEN_STALE", PROTECTED);
    }

    @Test
    void unknownCredentialState_returns401AuthTokenStale() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, false);
        String token = bearer(user, claims -> claims.put(SecurityState.CLAIM_CREDENTIAL_STATE, "LOCKED"));

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", token)),
                401, "AUTH_TOKEN_STALE", PROTECTED);
    }

    @Test
    void claimValidationRunsBeforeTheGatedAllowList() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, true, false);
        String token = bearer(user, claims -> claims.put(SecurityState.CLAIM_CREDENTIAL_EPOCH, 0L));

        assertError(mockMvc.perform(get("/api/v1/auth/onboarding/status")
                        .header("Authorization", token)),
                401, "AUTH_TOKEN_STALE", "/api/v1/auth/onboarding/status");
    }

    // ---------------------------------------------------------------------------------
    // 403 gate: ROTATION_REQUIRED while rotation is incomplete (sole 019-facing gate),
    // AUTH_SECURITY_STATE_REQUIRED for profile-only or undeterminable state (T099: pre-019 scope)
    // ---------------------------------------------------------------------------------

    @Test
    void temporaryCredentialGate_returns403OnProtectedRoute() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, true, false);

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", bearer(user))),
                403, "ROTATION_REQUIRED", PROTECTED);
    }

    @Test
    void profileGate_returns403OnProtectedRoute() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, true);

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", bearer(user))),
                403, "AUTH_SECURITY_STATE_REQUIRED", PROTECTED);
    }

    @Test
    void undeterminableDatabaseState_returns403OnProtectedRoute() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, false, false);
        doThrow(new IllegalStateException("credential state is inconsistent"))
                .when(credentialLifecycleService).evaluate(any(User.class), any(Instant.class));
        try {
            assertError(mockMvc.perform(get(PROTECTED).header("Authorization", bearer(user))),
                    403, "AUTH_SECURITY_STATE_REQUIRED", PROTECTED);
        } finally {
            reset(credentialLifecycleService);
        }
    }

    // ---------------------------------------------------------------------------------
    // 401 AUTH_ACCOUNT_NOT_ELIGIBLE (T099: pre-019 admin-surface scope; 019 A1/A2/A3 use
    // bare INVALID_CREDENTIALS for non-disclosing account denial instead)
    // ---------------------------------------------------------------------------------

    @Test
    void disabledAccount_returns401AuthAccountNotEligible() throws Exception {
        User user = createUser(AccountStatus.DISABLED, false, false);

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", bearer(user))),
                401, "AUTH_ACCOUNT_NOT_ELIGIBLE", PROTECTED);
    }

    @Test
    void suspendedAccount_returns401AuthAccountNotEligible() throws Exception {
        User user = createUser(AccountStatus.SUSPENDED, false, false);

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", bearer(user))),
                401, "AUTH_ACCOUNT_NOT_ELIGIBLE", PROTECTED);
    }

    @Test
    void deletedAccount_returns401AuthAccountNotEligible() throws Exception {
        User user = createUser(AccountStatus.DELETED, false, false);

        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", bearer(user))),
                401, "AUTH_ACCOUNT_NOT_ELIGIBLE", PROTECTED);
    }

    // ---------------------------------------------------------------------------------
    // Gated allow-list: only the exact routes remain reachable
    // ---------------------------------------------------------------------------------

    @Test
    void gatedAccountKeepsExactlyTheAllowListedRoutesReachable() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, true, false);

        // Gated but allow-listed.
        mockMvc.perform(get("/api/v1/auth/onboarding/status")
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingRequired").value(true));

        // Rotation-gated profile writes stay denied; onboarding completes after rotation.
        assertError(mockMvc.perform(put("/api/v1/auth/onboarding/profile")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Gated Member\",\"email\":\""
                                + user.getUsername() + "@example.test\",\"phoneNumber\":\""
                                + user.getPhoneNumber() + "\"}")),
                403, "ROTATION_REQUIRED", "/api/v1/auth/onboarding/profile");

        // Profile-only-gated accounts keep the profile write reachable.
        User profileGated = createUser(AccountStatus.ACTIVE, false, true);
        mockMvc.perform(put("/api/v1/auth/onboarding/profile")
                        .header("Authorization", bearer(profileGated))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Profile Member\",\"email\":\""
                                + profileGated.getUsername() + "@example.test\",\"phoneNumber\":\""
                                + uniquePhone() + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user.getUsername()
                                + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                // T099: canonical gate plus the permanent additive mirrors.
                .andExpect(jsonPath("$.securityState.mustChangePassword").value(true))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.rotationRequired").value(true))
                .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
                .andExpect(jsonPath("$.refreshToken", not(emptyOrNullString())));

        String[] tokens = signInTokens(user);
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + tokens[1] + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())));

        mockMvc.perform(post("/api/v1/auth/sign-out")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accessToken\":\"" + tokens[0] + "\",\"refreshToken\":\""
                                + tokens[1] + "\"}"))
                .andExpect(status().isOk());

        // Same gated state, but not allow-listed.
        assertError(mockMvc.perform(get(PROTECTED).header("Authorization", bearer(user))),
                403, "ROTATION_REQUIRED", PROTECTED);

        assertError(mockMvc.perform(get("/api/v1/users").header("Authorization", bearer(user))),
                403, "ROTATION_REQUIRED", "/api/v1/users");
    }

    @Test
    void firstLoginChangePasswordIsReachableWhileGated() throws Exception {
        User user = createUser(AccountStatus.ACTIVE, true, false);

        mockMvc.perform(post("/api/v1/auth/first-login/change-password")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\""
                                + ROTATED_PASSWORD + "\",\"confirmPassword\":\"" + ROTATED_PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rotationRequired").value(false))
                .andExpect(jsonPath("$.credentialState").value("ACTIVE"));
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

    private String bearer(User user) {
        return bearer(user, claims -> { });
    }

    private String bearer(User user, Consumer<Map<String, Object>> customizer) {
        Map<String, Object> claims = standardClaims(user);
        customizer.accept(claims);
        return "Bearer " + jwtUtil.generateToken(user.getUsername(), 3_600_000L, "access", claims);
    }

    private Map<String, Object> standardClaims(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", user.getId());
        claims.put("perm_epoch", user.getPermissionEpoch());
        claims.put(SecurityState.CLAIM_MUST_CHANGE_PASSWORD, user.isMustChangePassword());
        claims.put(SecurityState.CLAIM_ONBOARDING_REQUIRED, onboardingRequired(user));
        claims.put(SecurityState.CLAIM_ONBOARDING_MISSING, onboardingMissing(user));
        claims.put(SecurityState.CLAIM_CREDENTIAL_STATE, credentialState(user));
        claims.put(SecurityState.CLAIM_CREDENTIAL_EPOCH, user.getCredentialStateVersion());
        claims.put(SecurityState.CLAIM_SECURITY_STATE_VERSION, SecurityState.SECURITY_STATE_VERSION);
        return claims;
    }

    private String[] signInTokens(User user) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user.getUsername()
                                + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new String[]{extract(body, "accessToken"), extract(body, "refreshToken")};
    }

    private String extract(String body, String field) {
        String marker = "\"" + field + "\":\"";
        int start = body.indexOf(marker) + marker.length();
        return body.substring(start, body.indexOf('"', start));
    }

    private boolean onboardingRequired(User user) {
        return user.isMustChangePassword() || incompleteProfile(user);
    }

    private List<String> onboardingMissing(User user) {
        List<String> missing = new ArrayList<>();
        if (user.isMustChangePassword()) missing.add(SecurityState.ONBOARDING_MISSING_PASSWORD);
        if (incompleteProfile(user)) missing.add(SecurityState.ONBOARDING_MISSING_PROFILE);
        return missing;
    }

    private boolean incompleteProfile(User user) {
        return user.isProfileRequired()
                && (isBlank(user.getFullName()) || isBlank(user.getEmail()) || isBlank(user.getPhoneNumber()));
    }

    private String credentialState(User user) {
        if (user.isMustChangePassword()) {
            return user.getTemporaryPasswordExpiresAt() != null
                    && user.getTemporaryPasswordExpiresAt().isBefore(Instant.now())
                    ? SecurityState.CREDENTIAL_STATE_EXPIRED
                    : SecurityState.CREDENTIAL_STATE_TEMPORARY;
        }
        return SecurityState.CREDENTIAL_STATE_ACTIVE;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String uniquePhone() {
        return String.format("25670%07d", PHONE_SEQUENCE.incrementAndGet());
    }

    private User createUser(AccountStatus status, boolean temporary, boolean profileRequired) {
        String username = "gate-" + UUID.randomUUID().toString().substring(0, 8);
        Role memberRole = roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow();
        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode(PASSWORD))
                .accountStatus(status)
                .permissionEpoch(0L)
                .credentialStateVersion(temporary ? 1L : 0L)
                .profileRequired(profileRequired)
                .roles(new HashSet<>(Set.of(memberRole)))
                .build();
        if (temporary) {
            user.setMustChangePassword(true);
            user.setTemporaryPasswordExpiresAt(Instant.now().plusSeconds(86_400));
            user.setPasswordIssuedAt(Instant.now());
        }
        if (!profileRequired) {
            user.setFullName("Gated Member");
            user.setEmail(username + "@example.test");
            user.setPhoneNumber(uniquePhone());
        }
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
