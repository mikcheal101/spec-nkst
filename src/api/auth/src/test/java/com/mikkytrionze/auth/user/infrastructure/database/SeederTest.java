package com.mikkytrionze.auth.user.infrastructure.database;

import tools.jackson.databind.ObjectMapper;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.roles.domain.service.PermissionService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaseline;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaselineLoader;
import com.mikkytrionze.role.application.dto.ERole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SeederTest {

    @Mock PasswordEncoder passwordEncoder;
    @Mock PermissionService permissionService;
    @Mock PermissionRepository permissionRepository;
    @Mock RoleRepository roleRepository;
    @Mock UserRepository userRepository;
    @Mock CanonicalBaselineLoader baselineLoader;
    @Mock TransactionTemplate transactionTemplate;
    @Mock TemporaryCredentialService temporaryCredentialService;

    @Test
    void seedDatabase_reconcilesFromBaseline_withGeneratedRootCredentialAndProfileGate() throws Exception {
        Instant issuedAt = Instant.parse("2026-12-02T10:00:00Z");
        Instant expiresAt = issuedAt.plus(30, ChronoUnit.DAYS);
        TemporaryCredential credential = new TemporaryCredential("Generated!Seed9Passw0rd",
                "generated-hash", issuedAt, expiresAt);
        when(temporaryCredentialService.issue(any())).thenReturn(credential);

        CanonicalBaseline baseline = new CanonicalBaseline(
                "1.0.0", "2026-11-22T00:00:00Z", Map.of("type","test"),
                List.of(new CanonicalBaseline.UserSeed(1L,"super-admin",null,"ACTIVE",true,0)),
                List.of(new CanonicalBaseline.RoleSeed(1L,"SUPER_ADMIN","Super Admin",true,true,true)),
                List.of(new CanonicalBaseline.PermissionSeed(1L,"CHURCH:VIEW","CHURCH","VIEW","CAN_VIEW_CHURCH",true)),
                List.of(new CanonicalBaseline.RolePermissionSeed(1L,1L)),
                List.of(new CanonicalBaseline.UserRoleSeed(1L,1L)),
                Map.of()
        );
        when(baselineLoader.load()).thenReturn(baseline);
        when(permissionRepository.findByKey(anyString())).thenReturn(Optional.empty());
        when(permissionRepository.findByLegacyAlias(anyString())).thenReturn(Optional.empty());
        when(permissionRepository.findByResourceAndAction(anyString(), anyString())).thenReturn(Optional.empty());
        when(permissionRepository.save(any(Permission.class))).thenAnswer(i -> { Permission p=i.getArgument(0); if(p.getId()==null) p.setId(1L); return p; });
        when(roleRepository.findByName(ERole.SUPER_ADMIN)).thenReturn(Optional.empty());
        when(roleRepository.save(any(Role.class))).thenAnswer(i -> { Role r=i.getArgument(0); if(r.getId()==null) r.setId(1L); return r; });
        when(userRepository.findByUsername("super-admin")).thenReturn(Optional.empty());
        when(userRepository.findAll()).thenAnswer(i -> List.of(User.builder().id(1L).username("super-admin").rootSuperAdmin(true).accountStatus(com.mikkytrionze.auth.user.domain.model.AccountStatus.ACTIVE).build()));
        when(userRepository.save(any(User.class))).thenAnswer(i -> { User u=i.getArgument(0); if(u.getId()==null) u.setId(1L); return u; });

        doAnswer(invocation -> {
            Consumer<Object> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        Path output = Files.createTempDirectory("seed-output-test").resolve("super-admin-temporary-password.txt");
        Seeder seeder = new Seeder(passwordEncoder, permissionService, permissionRepository, roleRepository,
                userRepository, baselineLoader, new ObjectMapper(), transactionTemplate, temporaryCredentialService);
        seeder.setCredentialOutputPath(output.toString());
        seeder.setReconciliationReportPath(output.getParent().resolve("seed-reconciliation-report.json").toString());
        CommandLineRunner runner = seeder.seedDatabase();
        runner.run(new String[]{});

        verify(permissionRepository, atLeastOnce()).save(any(Permission.class));
        verify(roleRepository, atLeastOnce()).save(any(Role.class));
        verify(userRepository, atLeastOnce()).save(any(User.class));
        verify(temporaryCredentialService).issue(argThat(identity ->
                identity != null && "super-admin".equals(identity.username())
                        && identity.fullName() == null && identity.email() == null
                        && identity.phoneNumber() == null));
        assertTrue(Files.exists(output), "seed credential output must be written");
        assertEquals("Generated!Seed9Passw0rd", Files.readString(output));
        try {
            assertEquals(Set.of(java.nio.file.attribute.PosixFilePermission.OWNER_READ,
                            java.nio.file.attribute.PosixFilePermission.OWNER_WRITE),
                    Files.getPosixFilePermissions(output),
                    "seed credential file must be owner-read/write only");
        } catch (UnsupportedOperationException nonPosix) {
            // The CI/dev filesystems used by this project are POSIX; other platforms keep defaults.
        }

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<User> captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository, atLeastOnce()).save(captor.capture());
        User root = captor.getAllValues().stream().filter(u -> "super-admin".equals(u.getUsername()))
                .findFirst().orElseThrow();
        assertEquals("generated-hash", root.getPassword());
        assertTrue(root.isMustChangePassword());
        assertTrue(root.isProfileRequired());
        assertEquals(issuedAt, root.getPasswordIssuedAt());
        assertEquals(expiresAt, root.getTemporaryPasswordExpiresAt());
        assertEquals(expiresAt, root.getPasswordIssuedAt().plus(30, ChronoUnit.DAYS));
        assertNull(root.getFullName());
        assertNull(root.getEmail());
        assertNull(root.getPhoneNumber());
        assertNull(root.getProfileCompletedAt());
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    void seedDatabase_usesOperatorSuppliedInitialPassword_withoutWritingASeedFile() throws Exception {
        Instant issuedAt = Instant.parse("2026-12-02T10:00:00Z");
        Instant expiresAt = issuedAt.plus(30, ChronoUnit.DAYS);
        TemporaryCredential credential = new TemporaryCredential("Operator!Bootstrap2026",
                "operator-hash", issuedAt, expiresAt);
        when(temporaryCredentialService.issueFixed(any(), eq("Operator!Bootstrap2026")))
                .thenReturn(credential);

        CanonicalBaseline baseline = new CanonicalBaseline(
                "1.0.0", "2026-11-22T00:00:00Z", Map.of("type","test"),
                List.of(new CanonicalBaseline.UserSeed(1L,"super-admin",null,"ACTIVE",true,0)),
                List.of(new CanonicalBaseline.RoleSeed(1L,"SUPER_ADMIN","Super Admin",true,true,true)),
                List.of(new CanonicalBaseline.PermissionSeed(1L,"CHURCH:VIEW","CHURCH","VIEW","CAN_VIEW_CHURCH",true)),
                List.of(new CanonicalBaseline.RolePermissionSeed(1L,1L)),
                List.of(new CanonicalBaseline.UserRoleSeed(1L,1L)),
                Map.of()
        );
        when(baselineLoader.load()).thenReturn(baseline);
        when(permissionRepository.findByKey(anyString())).thenReturn(Optional.empty());
        when(permissionRepository.findByLegacyAlias(anyString())).thenReturn(Optional.empty());
        when(permissionRepository.findByResourceAndAction(anyString(), anyString())).thenReturn(Optional.empty());
        when(permissionRepository.save(any(Permission.class))).thenAnswer(i -> { Permission p=i.getArgument(0); if(p.getId()==null) p.setId(1L); return p; });
        when(roleRepository.findByName(ERole.SUPER_ADMIN)).thenReturn(Optional.empty());
        when(roleRepository.save(any(Role.class))).thenAnswer(i -> { Role r=i.getArgument(0); if(r.getId()==null) r.setId(1L); return r; });
        when(userRepository.findByUsername("super-admin")).thenReturn(Optional.empty());
        when(userRepository.findAll()).thenAnswer(i -> List.of(User.builder().id(1L).username("super-admin").rootSuperAdmin(true).accountStatus(com.mikkytrionze.auth.user.domain.model.AccountStatus.ACTIVE).build()));
        when(userRepository.save(any(User.class))).thenAnswer(i -> { User u=i.getArgument(0); if(u.getId()==null) u.setId(1L); return u; });
        doAnswer(invocation -> {
            Consumer<Object> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        Path output = Files.createTempDirectory("seed-output-test").resolve("super-admin-temporary-password.txt");
        Seeder seeder = new Seeder(passwordEncoder, permissionService, permissionRepository, roleRepository,
                userRepository, baselineLoader, new ObjectMapper(), transactionTemplate, temporaryCredentialService);
        seeder.setCredentialOutputPath(output.toString());
        seeder.setReconciliationReportPath(output.getParent().resolve("seed-reconciliation-report.json").toString());
        seeder.setInitialRootPassword("Operator!Bootstrap2026");
        seeder.seedDatabase().run(new String[]{});

        verify(temporaryCredentialService).issueFixed(argThat(identity ->
                identity != null && "super-admin".equals(identity.username())), eq("Operator!Bootstrap2026"));
        verify(temporaryCredentialService, never()).issue(any());
        assertFalse(Files.exists(output),
                "an operator-supplied credential must not create a second plaintext copy on disk");

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<User> captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository, atLeastOnce()).save(captor.capture());
        User root = captor.getAllValues().stream().filter(u -> "super-admin".equals(u.getUsername()))
                .findFirst().orElseThrow();
        assertEquals("operator-hash", root.getPassword());
        assertTrue(root.isMustChangePassword());
        assertTrue(root.isProfileRequired());
        assertEquals(expiresAt, root.getTemporaryPasswordExpiresAt());
    }

    @Test
    void seedDatabase_neverProfileGatesNonRootAccounts() throws Exception {
        CanonicalBaseline baseline = new CanonicalBaseline(
                "1.0.0", "2026-11-22T00:00:00Z", Map.of("type","test"),
                List.of(
                        new CanonicalBaseline.UserSeed(1L,"super-admin",null,"ACTIVE",true,0),
                        new CanonicalBaseline.UserSeed(2L,"staff-user","existing-hash","ACTIVE",false,0)),
                List.of(new CanonicalBaseline.RoleSeed(1L,"SUPER_ADMIN","Super Admin",true,true,true)),
                List.of(new CanonicalBaseline.PermissionSeed(1L,"CHURCH:VIEW","CHURCH","VIEW","CAN_VIEW_CHURCH",true)),
                List.of(new CanonicalBaseline.RolePermissionSeed(1L,1L)),
                List.of(),
                Map.of()
        );
        when(baselineLoader.load()).thenReturn(baseline);
        when(temporaryCredentialService.issue(any())).thenReturn(
                new TemporaryCredential("Generated!Seed9Passw0rd", "generated-hash", Instant.now(),
                        Instant.now().plus(30, ChronoUnit.DAYS)));
        when(permissionRepository.findByKey(anyString())).thenReturn(Optional.empty());
        when(permissionRepository.findByLegacyAlias(anyString())).thenReturn(Optional.empty());
        when(permissionRepository.findByResourceAndAction(anyString(), anyString())).thenReturn(Optional.empty());
        when(permissionRepository.save(any(Permission.class))).thenAnswer(i -> { Permission p=i.getArgument(0); if(p.getId()==null) p.setId(1L); return p; });
        when(roleRepository.findByName(ERole.SUPER_ADMIN)).thenReturn(Optional.empty());
        when(roleRepository.save(any(Role.class))).thenAnswer(i -> { Role r=i.getArgument(0); if(r.getId()==null) r.setId(1L); return r; });
        when(userRepository.findByUsername(anyString())).thenReturn(Optional.empty());
        when(userRepository.findAll()).thenAnswer(i -> List.of(User.builder().id(1L).username("super-admin").rootSuperAdmin(true).accountStatus(com.mikkytrionze.auth.user.domain.model.AccountStatus.ACTIVE).build()));
        when(userRepository.save(any(User.class))).thenAnswer(i -> { User u=i.getArgument(0); if(u.getId()==null) u.setId(1L); return u; });
        doAnswer(invocation -> {
            Consumer<Object> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        Path output = Files.createTempDirectory("seed-output-test").resolve("super-admin-temporary-password.txt");
        Seeder seeder = new Seeder(passwordEncoder, permissionService, permissionRepository, roleRepository,
                userRepository, baselineLoader, new ObjectMapper(), transactionTemplate, temporaryCredentialService);
        seeder.setCredentialOutputPath(output.toString());
        seeder.setReconciliationReportPath(output.getParent().resolve("seed-reconciliation-report.json").toString());
        seeder.seedDatabase().run(new String[]{});

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<User> captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository, atLeastOnce()).save(captor.capture());
        User staff = captor.getAllValues().stream().filter(u -> "staff-user".equals(u.getUsername()))
                .findFirst().orElseThrow();
        assertFalse(staff.isProfileRequired(), "non-root seeded accounts must not be profile-gated");
        assertEquals("existing-hash", staff.getPassword());
        assertFalse(staff.isMustChangePassword());
    }
}
