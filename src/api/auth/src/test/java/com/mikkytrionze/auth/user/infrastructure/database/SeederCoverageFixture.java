package com.mikkytrionze.auth.user.infrastructure.database;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.roles.domain.repository.RoleRepository;
import com.mikkytrionze.auth.roles.domain.service.PermissionService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaseline;
import com.mikkytrionze.auth.user.infrastructure.database.seed.CanonicalBaselineLoader;
import com.mikkytrionze.role.application.dto.ERole;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mock;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * Shared stateful-repository harness for the Seeder branch-coverage tests: every test drives
 * the real {@link Seeder#seedDatabase()} runner, so a branch is only covered when the
 * production reconciliation path actually reaches it.
 */
abstract class SeederCoverageFixture {

    @Mock protected PasswordEncoder passwordEncoder;
    @Mock protected PermissionService permissionService;
    @Mock protected PermissionRepository permissionRepository;
    @Mock protected RoleRepository roleRepository;
    @Mock protected UserRepository userRepository;
    @Mock protected CanonicalBaselineLoader baselineLoader;
    @Mock protected TransactionTemplate transactionTemplate;
    @Mock protected TemporaryCredentialService temporaryCredentialService;

    protected final ObjectMapper mapper = new ObjectMapper();
    protected final Map<String, Permission> permissionsByKey = new HashMap<>();
    protected final Map<String, Permission> permissionsByLegacyAlias = new HashMap<>();
    protected final Map<String, Permission> permissionsByName = new HashMap<>();
    protected final Map<ERole, Role> rolesByName = new HashMap<>();
    protected final Map<String, User> usersByUsername = new HashMap<>();
    protected Path dir;
    protected Path reportPath;

    @BeforeEach
    void setUpFixture() throws IOException {
        dir = Files.createTempDirectory("seeder-coverage");
        reportPath = dir.resolve("report.json");
        doAnswer(invocation -> {
            Consumer<Object> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
        when(permissionRepository.findByKey(anyString()))
                .thenAnswer(i -> Optional.ofNullable(permissionsByKey.get(i.getArgument(0))));
        when(permissionRepository.findByLegacyAlias(anyString()))
                .thenAnswer(i -> Optional.ofNullable(permissionsByLegacyAlias.get(i.getArgument(0))));
        when(permissionRepository.findByName(anyString()))
                .thenAnswer(i -> Optional.ofNullable(permissionsByName.get(i.getArgument(0))));
        when(permissionRepository.findByResourceAndAction(anyString(), anyString()))
                .thenAnswer(i -> permissionsByKey.values().stream()
                        .filter(p -> Objects.equals(p.getResource(), i.getArgument(0))
                                && Objects.equals(p.getAction(), i.getArgument(1)))
                        .findFirst());
        when(permissionRepository.save(any(Permission.class))).thenAnswer(i -> i.getArgument(0));
        when(roleRepository.findByName(any(ERole.class)))
                .thenAnswer(i -> Optional.ofNullable(rolesByName.get(i.getArgument(0))));
        when(roleRepository.save(any(Role.class))).thenAnswer(i -> i.getArgument(0));
        when(userRepository.findByUsername(anyString()))
                .thenAnswer(i -> Optional.ofNullable(usersByUsername.get(i.getArgument(0))));
        when(userRepository.save(any(User.class))).thenAnswer(i -> {
            User user = i.getArgument(0);
            usersByUsername.put(user.getUsername(), user);
            return user;
        });
        when(userRepository.findAll()).thenReturn(List.of(User.builder().id(1L).username("root")
                .rootSuperAdmin(true).accountStatus(AccountStatus.ACTIVE).build()));
        when(passwordEncoder.encode(anyString())).thenReturn("hashed");
        when(temporaryCredentialService.issue(any())).thenReturn(new TemporaryCredential(
                "Generated!Passw0rd", "generated-hash", Instant.parse("2026-12-19T00:00:00Z"),
                Instant.parse("2027-01-18T00:00:00Z")));
        when(temporaryCredentialService.issueFixed(any(), anyString())).thenReturn(new TemporaryCredential(
                "Operator!Passw0rd", "operator-hash", Instant.parse("2026-12-19T00:00:00Z"),
                Instant.parse("2027-01-18T00:00:00Z")));
    }

    protected void seed(CanonicalBaseline baseline) throws IOException {
        when(baselineLoader.load()).thenReturn(baseline);
        Seeder seeder = new Seeder(passwordEncoder, permissionService, permissionRepository, roleRepository,
                userRepository, baselineLoader, mapper, transactionTemplate, temporaryCredentialService);
        seeder.setCredentialOutputPath(dir.resolve("credential.txt").toString());
        seeder.setReconciliationReportPath(reportPath.toString());
        try {
            seeder.seedDatabase().run();
        } catch (IOException | RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Seed run failed", ex);
        }
    }

    protected List<String> report(String field) throws IOException {
        List<String> entries = new ArrayList<>();
        for (JsonNode node : mapper.readTree(Files.readString(reportPath)).path(field)) {
            entries.add(node.asText());
        }
        return entries;
    }

    protected static CanonicalBaseline baseline(List<CanonicalBaseline.RoleSeed> roles,
            List<CanonicalBaseline.PermissionSeed> permissions, List<CanonicalBaseline.UserSeed> users,
            List<CanonicalBaseline.UserRoleSeed> userRoles, List<String> unmanaged) {
        return new CanonicalBaseline("1.0.0", "2026-12-19T00:00:00Z", Map.of("type", "test"),
                users, roles, permissions, List.of(), userRoles, Map.of(), unmanaged);
    }

    protected static CanonicalBaseline baseline(List<CanonicalBaseline.RoleSeed> roles,
            List<CanonicalBaseline.PermissionSeed> permissions) {
        return baseline(roles, permissions, List.of(), List.of(), List.of());
    }

    protected static Permission permission(Long id, String key, String createdBy) {
        return Permission.builder().id(id).key(key).createdBy(createdBy).build();
    }
}
