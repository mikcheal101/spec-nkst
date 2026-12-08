package com.mikkytrionze.auth.integration;

import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.domain.model.AuditLog;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.role.application.dto.ERole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T137 (auth-contract §5.6): pins the T125 scoping decision — nulling applies
 * to A3/refresh only. A1 denial rows for known accounts keep the member
 * reference (admin forensics for expiry/reprovision + temporary-lifecycle
 * accountability), and A2 rows keep the authenticated actor (SC-007). A3
 * denials null both. If A1 is ever nulled, this test fails and §§3.6/4.6 must
 * be amended per the alternative branch.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "auth.ratelimit.signin.max-attempts=50",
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
class AuthDenialIdentityScopeIT {

    private static final String TEMPORARY_PASSWORD = "Temp0rary!Pass1";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired RoleRepository roleRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired AuditLogRepository auditLogRepository;

    @BeforeEach
    void reset() {
        TestInfraConfig.reset();
        if (roleRepository.findByName(ERole.MEMBER_UNBAPTISED).isEmpty()) {
            roleRepository.save(Role.builder().name(ERole.MEMBER_UNBAPTISED)
                    .displayName(ERole.MEMBER_UNBAPTISED.name()).permissions(new HashSet<>()).build());
        }
    }

    @Test
    void a1_wrongPasswordDenial_keepsMemberReference_whileA3Denial_nullsIt() throws Exception {
        User tempUser = temporaryUser();
        User rotatedUser = rotatedUser();

        mockMvc.perform(post("/api/v1/auth/first-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + tempUser.getUsername()
                                + "\",\"temporaryPassword\":\"Wrong!Passw0rd9\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + rotatedUser.getUsername()
                                + "\",\"password\":\"Wrong!Passw0rd9\"}"))
                .andExpect(status().isUnauthorized());

        List<AuditLog> a1Denied = auditLogRepository.findAll().stream()
                .filter(a -> "auth.first_login.denied".equals(a.getAction()))
                .filter(a -> String.valueOf(tempUser.getId()).equals(a.getResourceId()))
                .toList();
        assertThat(a1Denied).isNotEmpty();
        for (AuditLog row : a1Denied) {
            assertThat(row.getActorUserId()).isEqualTo(tempUser.getId());
            assertThat(row.getActorUsername()).isEqualTo(tempUser.getUsername());
        }

        List<AuditLog> a3Denied = auditLogRepository.findAll().stream()
                .filter(a -> "AUTH_SIGN_IN".equals(a.getAction()))
                .filter(a -> "DENIED".equals(a.getOutcome()))
                .toList();
        assertThat(a3Denied).isNotEmpty();
        for (AuditLog row : a3Denied) {
            assertThat(row.getActorUsername()).isNull();
            assertThat(row.getActorUserId()).isNull();
            assertThat(row.getResourceId()).isNull();
        }
    }

    private User temporaryUser() {
        String username = "t137-a1-" + UUID.randomUUID().toString().substring(0, 8);
        Role memberRole = roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow();
        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode(TEMPORARY_PASSWORD))
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(true)
                .temporaryPasswordExpiresAt(Instant.now().plusSeconds(86_400))
                .passwordIssuedAt(Instant.now().minusSeconds(60))
                .permissionEpoch(0L)
                .credentialStateVersion(1L)
                .roles(new HashSet<>(Set.of(memberRole)))
                .build();
        return userRepository.save(user);
    }

    private User rotatedUser() {
        String username = "t137-a3-" + UUID.randomUUID().toString().substring(0, 8);
        Role memberRole = roleRepository.findByName(ERole.MEMBER_UNBAPTISED).orElseThrow();
        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode("N3w!SecurePassphrase"))
                .accountStatus(AccountStatus.ACTIVE)
                .mustChangePassword(false)
                .permissionEpoch(0L)
                .credentialStateVersion(2L)
                .roles(new HashSet<>(Set.of(memberRole)))
                .build();
        return userRepository.save(user);
    }
}
