package com.mikkytrionze.auth.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.user.application.service.UserGovernanceService;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.role.application.dto.ERole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T020 fail-first integration test for the 019 7-day member temporary-credential
 * lifecycle (R-02; FR-001, FR-009):
 * provision &rarr; TTL window honors
 * {@code auth.credentials.temporary-ttl-days=7} &rarr; expiry denial &rarr;
 * admin-only reprovision &rarr; success.
 *
 * <p>EXPECTED T026 CONTRACT. {@code InternalCredentialController.provision} plus
 * {@code UserGovernanceService.resetCredential} (T026) must verify/extend the
 * 7-day member credential path so that TTL honors the configured 7 days,
 * plaintext is single-reveal, and reprovisioning is admin-only with a
 * credential-version bump plus audit. This class currently FAILS at
 * {@link #memberSelfReprovision_deniedRequiresAdmin}: a plain member can reset
 * its own expired temporary credential today (self-service reprovision), which
 * R-02 rejects &mdash; only an authorized admin reprovisioning or reset may
 * issue a new temporary credential.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.liquibase.LiquibaseAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestInfraConfig.class)
class MemberTemporaryCredentialLifecycleIT {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired AuditLogRepository auditLogRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired UserGovernanceService userGovernanceService;

    final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${auth.credentials.temporary-ttl-days:30}")
    int temporaryTtlDays;

    User superAdmin;

    @BeforeEach
    void setUp() {
        TestInfraConfig.reset();
        SecurityContextHolder.clearContext();
        ensureRole(ERole.SUPER_ADMIN);
        ensureRole(ERole.MEMBER_UNBAPTISED);
        superAdmin = ensureUser("t20-sa-" + compactUuid(), Set.of(ERole.SUPER_ADMIN));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void provision_issuesSevenDaySingleRevealCredential() {
        asActor(superAdmin.getUsername());
        String username = memberUsername();

        UserGovernanceService.ManagedUserResponse response =
                userGovernanceService.provisionUser(username, null, Set.of(), null);

        assertNotNull(response.oneTimePassword(), "provisioning must reveal the plaintext exactly once");
        User member = userRepository.findByUsername(username).orElseThrow();
        assertTrue(member.isMustChangePassword(), "provisioned member must be gated on rotation");
        assertNotNull(member.getPasswordIssuedAt());
        assertEquals(member.getPasswordIssuedAt().plus(7, ChronoUnit.DAYS),
                member.getTemporaryPasswordExpiresAt(),
                "expiry must be issuance + 7 days (R-02), not the 011 30-day value");
        assertTrue(passwordEncoder.matches(response.oneTimePassword(), member.getPassword()));
        assertEquals(1L, member.getCredentialStateVersion(),
                "provisioning must bump the credential version from 0");

        // Single-reveal: later reads never reproduce the plaintext.
        assertNull(userGovernanceService.getUser(member.getId()).oneTimePassword());
        assertTrue(userGovernanceService.listUsers().stream()
                .allMatch(row -> row.oneTimePassword() == null));

        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(a -> "USER_PROVISIONED".equals(a.getAction()) && "SUCCESS".equals(a.getOutcome())));
    }

    @Test
    void temporaryTtl_honorsConfiguredSevenDays() {
        assertEquals(7, temporaryTtlDays,
                "auth.credentials.temporary-ttl-days must be 7 for 019 member credentials (R-02)");
    }

    @Test
    void expiredTemporaryCredential_deniesSignIn() throws Exception {
        asActor(superAdmin.getUsername());
        String username = memberUsername();
        UserGovernanceService.ManagedUserResponse response =
                userGovernanceService.provisionUser(username, null, Set.of(), null);
        User member = userRepository.findByUsername(username).orElseThrow();
        member.setTemporaryPasswordExpiresAt(Instant.now().minusSeconds(60));
        userRepository.save(member);

        // The password itself is still valid: denial is purely the expired window.
        User reloaded = userRepository.findByUsername(username).orElseThrow();
        assertTrue(passwordEncoder.matches(response.oneTimePassword(), reloaded.getPassword()));

        // T108 (019; FR-015): expiry never leaks to the wire — the response
        // shares the exact non-disclosing 401 INVALID_CREDENTIALS shape while
        // the AUTH_SIGN_IN denial audit row keeps the internal expiry reason.
        mockMvc.perform(post("/api/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", response.oneTimePassword()))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.message").value("Invalid credentials"));

        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(a -> "AUTH_SIGN_IN".equals(a.getAction()) && "DENIED".equals(a.getOutcome())));
    }

    @Test
    void memberSelfReprovision_deniedRequiresAdmin() {
        asActor(superAdmin.getUsername());
        String username = memberUsername();
        userGovernanceService.provisionUser(username, null, Set.of(), null);
        User member = userRepository.findByUsername(username).orElseThrow();
        member.setTemporaryPasswordExpiresAt(Instant.now().minusSeconds(60));
        userRepository.save(member);

        // A plain member must not mint a fresh temporary credential for itself:
        // recovery is admin-only (R-02). T026 implements this denial.
        asActor(username);
        ApiException denied = assertThrows(ApiException.class,
                () -> userGovernanceService.resetCredential(member.getId(), null),
                "member self-service reprovision must be denied; only an admin may reprovision");
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatus());
        assertEquals("AUTH_FORBIDDEN", denied.getCode());

        // Another plain member cannot reprovision this account either.
        User other = ensureUser(memberUsername(), Set.of(ERole.MEMBER_UNBAPTISED));
        asActor(other.getUsername());
        ApiException crossDenied = assertThrows(ApiException.class,
                () -> userGovernanceService.resetCredential(member.getId(), null));
        assertEquals(HttpStatus.FORBIDDEN, crossDenied.getStatus());
    }

    @Test
    void adminReprovision_renewsWindowBumpsVersionAndAudits() throws Exception {
        asActor(superAdmin.getUsername());
        String username = memberUsername();
        UserGovernanceService.ManagedUserResponse provisioned =
                userGovernanceService.provisionUser(username, null, Set.of(), null);
        User member = userRepository.findByUsername(username).orElseThrow();
        long versionBefore = member.getCredentialStateVersion();
        member.setTemporaryPasswordExpiresAt(Instant.now().minusSeconds(60));
        userRepository.save(member);

        asActor(superAdmin.getUsername());
        UserGovernanceService.CredentialResetResponse reset =
                userGovernanceService.resetCredential(member.getId(), null);

        assertNotNull(reset.temporaryPassword());
        assertNotEquals(provisioned.oneTimePassword(), reset.temporaryPassword(),
                "reprovision must issue a fresh credential, never repeat the old one");
        User renewed = userRepository.findByUsername(username).orElseThrow();
        assertTrue(passwordEncoder.matches(reset.temporaryPassword(), renewed.getPassword()));
        assertFalse(passwordEncoder.matches(provisioned.oneTimePassword(), renewed.getPassword()),
                "the expired credential must no longer authenticate");
        assertTrue(renewed.isMustChangePassword());
        assertNull(renewed.getTemporaryCredentialConsumedAt());
        assertEquals(versionBefore + 1, renewed.getCredentialStateVersion(),
                "admin reprovision must bump the credential version");
        assertEquals(renewed.getPasswordIssuedAt().plus(7, ChronoUnit.DAYS),
                renewed.getTemporaryPasswordExpiresAt(),
                "reprovision must open a fresh 7-day window");
        assertTrue(renewed.getTemporaryPasswordExpiresAt()
                .isAfter(Instant.now().plus(6, ChronoUnit.DAYS)));
        assertTrue(auditLogRepository.findAll().stream()
                .anyMatch(a -> "CREDENTIAL_RESET".equals(a.getAction()) && "SUCCESS".equals(a.getOutcome())));

        // Recovery succeeds: the renewed credential signs in and stays gated on rotation.
        mockMvc.perform(post("/api/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", reset.temporaryPassword()))))
                .andExpect(status().isOk());
    }

    void asActor(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, "n/a"));
    }

    String memberUsername() {
        return "t20member" + compactUuid();
    }

    String compactUuid() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    Role ensureRole(ERole name) {
        return roleRepository.findByName(name).orElseGet(() -> roleRepository.save(Role.builder()
                .name(name).protectedRole(name == ERole.SUPER_ADMIN).permissions(new HashSet<>()).build()));
    }

    User ensureUser(String username, Set<ERole> roles) {
        Set<Role> resolved = new HashSet<>();
        for (ERole name : roles) resolved.add(ensureRole(name));
        return userRepository.findByUsername(username).orElseGet(() -> userRepository.save(User.builder()
                .username(username)
                .password(passwordEncoder.encode("T20-test-only-" + UUID.randomUUID()))
                .accountStatus(AccountStatus.ACTIVE)
                .rootSuperAdmin(false)
                .permissionEpoch(0L)
                .roles(resolved)
                .permissions(new HashSet<>())
                .build()));
    }
}
