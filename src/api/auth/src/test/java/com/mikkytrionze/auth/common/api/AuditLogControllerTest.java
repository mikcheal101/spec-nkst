package com.mikkytrionze.auth.common.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mikkytrionze.auth.TestInfraConfig;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.domain.model.AuditLog;
import com.mikkytrionze.auth.common.domain.repository.AuditLogRepository;
import com.mikkytrionze.auth.roles.domain.model.Permission;
import com.mikkytrionze.auth.roles.domain.repository.PermissionRepository;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T079 - regression pin for the auth-local {@code /api/v1/audit-logs} endpoint.
 * Auth operations keep writing and reading their audit rows here while the
 * immutable ledger is added beside them.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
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
class AuditLogControllerTest {

    private static final String AUDIT_READ_PERMISSION = "AUDIT:READ";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private AuditLogService auditLogService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PermissionRepository permissionRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        TestInfraConfig.reset();
        SecurityContextHolder.clearContext();
        auditLogRepository.deleteAll();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void authOperationAuditRowsAreStillServedLocally() throws Exception {
        User reader = auditReader();
        auditLogService.record("USER_ROLE_ASSIGNED", "USER", "7", "SUCCESS", null,
                11L, "admin-a", null, null, "127.0.0.1", "JUnit");

        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("USER_ROLE_ASSIGNED"))
                .andExpect(jsonPath("$.content[0].resourceType").value("USER"))
                .andExpect(jsonPath("$.content[0].resourceId").value("7"))
                .andExpect(jsonPath("$.content[0].outcome").value("SUCCESS"));
    }

    @ParameterizedTest
    @CsvSource({
            "action, USER_ROLE_ASSIGNED",
            "actor, admin-a",
            "actorUserId, 11",
            "correlationId, corr-1"
    })
    void eachFilterAloneNarrowsToTheMatchingRow(String filter, String value) throws Exception {
        User reader = auditReader();
        saveRow("USER_ROLE_ASSIGNED", "USER", "7", 11L, "admin-a", "corr-1");
        saveRow("ROLE_UPDATED", "ROLE", "9", 12L, "admin-b", "corr-2");

        mockMvc.perform(get("/api/v1/audit-logs")
                        .param(filter, value)
                        .header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("USER_ROLE_ASSIGNED"));
    }

    @ParameterizedTest
    @CsvSource({
            "action, ROLE_DELETED",
            "actor, admin-z",
            "actorUserId, 99",
            "correlationId, corr-9"
    })
    void eachFilterAloneCanExcludeEveryRow(String filter, String value) throws Exception {
        User reader = auditReader();
        saveRow("USER_ROLE_ASSIGNED", "USER", "7", 11L, "admin-a", "corr-1");
        saveRow("ROLE_UPDATED", "ROLE", "9", 12L, "admin-b", "corr-2");

        mockMvc.perform(get("/api/v1/audit-logs")
                        .param(filter, value)
                        .header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void filtersNarrowTheResultBeforePagination() throws Exception {
        User reader = auditReader();
        saveRow("USER_ROLE_ASSIGNED", "USER", "7", 11L, "admin-a", "corr-1");
        saveRow("ROLE_UPDATED", "ROLE", "9", 12L, "admin-b", "corr-2");

        mockMvc.perform(get("/api/v1/audit-logs")
                        .param("action", " user_role_assigned ")
                        .param("actor", " ADMIN-A ")
                        .param("actorUserId", "11")
                        .param("correlationId", "corr-1")
                        .header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("USER_ROLE_ASSIGNED"));
    }

    @Test
    void targetUserIdFilterStaysScopedToUserResources() throws Exception {
        User reader = auditReader();
        saveRow("USER_ROLE_ASSIGNED", "USER", "7", 11L, "admin-a", "corr-1");
        saveRow("ROLE_UPDATED", "ROLE", "7", 12L, "admin-b", "corr-2");

        mockMvc.perform(get("/api/v1/audit-logs")
                        .param("targetUserId", "7")
                        .header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("USER_ROLE_ASSIGNED"));
    }

    @Test
    void blankFiltersReturnTheUnfilteredPage() throws Exception {
        User reader = auditReader();
        saveRow("USER_ROLE_ASSIGNED", "USER", "7", 11L, "admin-a", "corr-1");
        saveRow("ROLE_UPDATED", "ROLE", "9", 12L, "admin-b", "corr-2");

        mockMvc.perform(get("/api/v1/audit-logs")
                        .param("action", "  ")
                        .param("actor", "")
                        .header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void pageableSlicesContentButKeepsTheFullTotal() throws Exception {
        User reader = auditReader();
        saveRow("USER_ROLE_ASSIGNED", "USER", "7", 11L, "admin-a", "corr-1");
        saveRow("ROLE_UPDATED", "ROLE", "9", 12L, "admin-b", "corr-2");

        mockMvc.perform(get("/api/v1/audit-logs")
                        .param("page", "0")
                        .param("size", "1")
                        .header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void endpointRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void endpointRequiresAnAuditCapableAuthority() throws Exception {
        User plain = userRepository.save(User.builder()
                .username(unique("audit-plain"))
                .password(passwordEncoder.encode("Audit!Passw0rd1"))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .credentialStateVersion(0L)
                .build());

        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(plain)))
                .andExpect(status().isForbidden());
    }

    @Test
    void endpointRejectsAnUnrelatedAuthority() throws Exception {
        User reportsReader = userWithPermission("REPORTS:READ", "can_read_reports", "REPORTS", "READ");

        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(reportsReader)))
                .andExpect(status().isForbidden());
    }

    /**
     * The installation-wide audit trail is gated by AUDIT:READ only. SETTINGS:READ and
     * ROLES:READ used to open it; they must not any more, even though the same principal
     * carries every alias of those permissions as authorities.
     */
    @ParameterizedTest
    @ValueSource(strings = {"SETTINGS:READ", "ROLES:READ"})
    void endpointRejectsNonAuditGovernanceAuthorities(String key) throws Exception {
        String[] parts = key.split(":");
        User nonAuditReader = userWithPermission(key, "legacy_" + parts[0].toLowerCase(),
                parts[0], parts[1]);

        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(nonAuditReader)))
                .andExpect(status().isForbidden());
    }

    @Test
    void endpointAcceptsTheAuditReadPermissionOnly() throws Exception {
        User auditReader = auditReader();

        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(auditReader)))
                .andExpect(status().isOk());
    }

    @Test
    void rateLimitIsPerPrincipalNotPerRemoteAddress() throws Exception {
        User alice = auditReader();
        User bob = auditReader();

        for (int i = 0; i < 60; i++) {
            mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(alice)))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(alice)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        // Same remote address (MockMvc's default), different principal: own budget.
        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(bob)))
                .andExpect(status().isOk());
    }

    @Test
    void auditReadAloneGrantsTheAuditEndpointAndNoOtherGovernanceSurface() throws Exception {
        User auditOnly = auditReader();

        mockMvc.perform(get("/api/v1/audit-logs").header("Authorization", bearer(auditOnly)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/system-configurations").header("Authorization", bearer(auditOnly)))
                .andExpect(status().isForbidden());
    }

    private User auditReader() {
        return userWithPermission(AUDIT_READ_PERMISSION, "can_read_audit", "AUDIT", "READ");
    }

    private User userWithPermission(String key, String name, String resource, String action) {
        Permission permission = permissionRepository.findByKey(key)
                .orElseGet(() -> permissionRepository.save(Permission.builder()
                        .key(key)
                        .name(name)
                        .resource(resource)
                        .action(action)
                        .build()));
        return userRepository.save(User.builder()
                .username(unique("audit-reader"))
                .password(passwordEncoder.encode("Audit!Passw0rd1"))
                .accountStatus(AccountStatus.ACTIVE)
                .permissionEpoch(0L)
                .credentialStateVersion(0L)
                .permissions(new HashSet<>(Set.of(permission)))
                .build());
    }

    private String bearer(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", user.getId());
        claims.put("perm_epoch", user.getPermissionEpoch());
        claims.put(SecurityState.CLAIM_MUST_CHANGE_PASSWORD, false);
        claims.put(SecurityState.CLAIM_ONBOARDING_REQUIRED, false);
        claims.put(SecurityState.CLAIM_ONBOARDING_MISSING, List.of());
        claims.put(SecurityState.CLAIM_CREDENTIAL_STATE, SecurityState.CREDENTIAL_STATE_ACTIVE);
        claims.put(SecurityState.CLAIM_CREDENTIAL_EPOCH, user.getCredentialStateVersion());
        claims.put(SecurityState.CLAIM_SECURITY_STATE_VERSION, SecurityState.SECURITY_STATE_VERSION);
        return "Bearer " + jwtUtil.generateToken(user.getUsername(), 3_600_000L, "access", claims);
    }

    private void saveRow(String action, String resourceType, String resourceId, Long actorUserId,
            String actorUsername, String correlationId) {
        auditLogRepository.save(AuditLog.builder()
                .id(UUID.randomUUID().toString())
                .occurredAt(Instant.now())
                .action(action)
                .resourceType(resourceType)
                .resourceId(resourceId)
                .actorUserId(actorUserId)
                .actorUsername(actorUsername)
                .outcome("SUCCESS")
                .correlationId(correlationId)
                .build());
    }

    private String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
