package com.mikkytrionze.auth.user.infrastructure.database;

import com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.roles.domain.service.PermissionService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaseline;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaselineLoader;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.role.application.dto.ERole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * T032 targeted test for HYG-US3-MAG-022: the reconciliation report destination resolves
 * from configuration ({@code auth.seed.reconciliation-report-path}) with the previous
 * location as the documented default. The default constant pins the exact previous path.
 */
@ExtendWith(MockitoExtension.class)
class SeederReportPathTest {

    @Mock PasswordEncoder passwordEncoder;
    @Mock PermissionService permissionService;
    @Mock PermissionRepository permissionRepository;
    @Mock RoleRepository roleRepository;
    @Mock UserRepository userRepository;
    @Mock CanonicalBaselineLoader baselineLoader;
    @Mock TransactionTemplate transactionTemplate;
    @Mock TemporaryCredentialService temporaryCredentialService;

    @Test
    void defaultReportPathPreservesPreviousLocation() {
        assertEquals(
                "specs/007-engr-003-backend-auth-super-admin-verification/artifacts/seed-reconciliation-report.json",
                AuthPolicyConstants.DEFAULT_SEED_RECONCILIATION_REPORT_PATH,
                "the externalized default must preserve the exact previous location");
    }

    @Test
    void seedDatabase_writesReconciliationReportToConfiguredPath() throws Exception {
        Instant issuedAt = Instant.parse("2026-12-02T10:00:00Z");
        Instant expiresAt = issuedAt.plus(30, ChronoUnit.DAYS);
        when(temporaryCredentialService.issue(any())).thenReturn(
                new TemporaryCredential("Generated!Seed9Passw0rd", "generated-hash", issuedAt, expiresAt));
        CanonicalBaseline baseline = new CanonicalBaseline(
                "1.0.0", "2026-11-22T00:00:00Z", Map.of("type", "test"),
                List.of(new CanonicalBaseline.UserSeed(1L, "super-admin", null, "ACTIVE", true, 0)),
                List.of(new CanonicalBaseline.RoleSeed(1L, "SUPER_ADMIN", "Super Admin", true, true, true)),
                List.of(new CanonicalBaseline.PermissionSeed(1L, "CHURCH:VIEW", "CHURCH", "VIEW", "CAN_VIEW_CHURCH", true)),
                List.of(new CanonicalBaseline.RolePermissionSeed(1L, 1L)),
                List.of(new CanonicalBaseline.UserRoleSeed(1L, 1L)),
                Map.of());
        when(baselineLoader.load()).thenReturn(baseline);
        when(permissionRepository.findByKey(anyString())).thenReturn(Optional.empty());
        when(permissionRepository.findByLegacyAlias(anyString())).thenReturn(Optional.empty());
        when(permissionRepository.findByResourceAndAction(anyString(), anyString())).thenReturn(Optional.empty());
        when(permissionRepository.save(any(com.mikkytrionze.auth.roles.domain.model.Permission.class)))
                .thenAnswer(i -> i.getArgument(0));
        when(roleRepository.findByName(ERole.SUPER_ADMIN)).thenReturn(Optional.empty());
        when(roleRepository.save(any(com.mikkytrionze.auth.roles.domain.model.Role.class)))
                .thenAnswer(i -> i.getArgument(0));
        when(userRepository.findByUsername("super-admin")).thenReturn(Optional.empty());
        when(userRepository.findAll()).thenReturn(List.of(User.builder().id(1L).username("super-admin")
                .rootSuperAdmin(true)
                .accountStatus(com.mikkytrionze.auth.user.domain.model.AccountStatus.ACTIVE).build()));
        when(userRepository.save(any(User.class))).thenAnswer(i -> {
            User u = i.getArgument(0);
            if (u.getId() == null) u.setId(1L);
            return u;
        });
        doAnswer(invocation -> {
            Consumer<Object> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        Path dir = Files.createTempDirectory("seed-report-test");
        Path credentialOutput = dir.resolve("super-admin-temporary-password.txt");
        Path reportOutput = dir.resolve("custom-report.json");
        Seeder seeder = new Seeder(passwordEncoder, permissionService, permissionRepository, roleRepository,
                userRepository, baselineLoader, new ObjectMapper(), transactionTemplate, temporaryCredentialService);
        seeder.setCredentialOutputPath(credentialOutput.toString());
        seeder.setReconciliationReportPath(reportOutput.toString());
        seeder.seedDatabase().run(new String[]{});

        assertTrue(Files.exists(reportOutput), "reconciliation report must be written to the configured path");
        assertTrue(Files.readString(reportOutput).contains("super-admin"),
                "reconciliation report must capture the reconciled seed");
    }
}
