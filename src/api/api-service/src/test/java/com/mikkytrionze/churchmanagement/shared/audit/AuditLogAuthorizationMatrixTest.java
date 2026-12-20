package com.mikkytrionze.churchmanagement.shared.audit;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regression pin for the {@code @PreAuthorize} matrix on the installation-wide audit read.
 *
 * <p>This endpoint has no church predicate: any admitted caller sees every actor, IP
 * address, user agent, and before/after payload in the installation. It therefore
 * accepts exactly {@code AUDIT:READ} plus its legacy aliases, matching the auth-owned
 * endpoint for the same path. {@code SETTINGS:READ} and {@code ROLES:READ} used to open
 * it and must never do so again. The sibling {@code AuditLogQueryFilterTest} constructs
 * the controller directly and cannot see these annotations; this test drives the real
 * filter chain and the real method-security proxy.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.main.allow-bean-definition-overriding=true",
        "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class AuditLogAuthorizationMatrixTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RoleAssignmentProvenanceService provenanceService;

    @Test
    void unauthenticatedReadIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(provenanceService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AUDIT:READ", "CAN_READ_AUDIT", "can_read_audit"})
    void auditReadAndItsLegacyAliasesAreAccepted(String authority) throws Exception {
        when(provenanceService.search(any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(user("auditor").authorities(new SimpleGrantedAuthority(authority))))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SETTINGS:READ", "ROLES:READ"})
    void governanceReadsDoNotOpenTheAuditTrail(String authority) throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(user("governance").authorities(new SimpleGrantedAuthority(authority))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(provenanceService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ROLE_SUPER_ADMIN", "SUPER_ADMIN"})
    void superAdminRolesDoNotOpenTheAuditTrail(String authority) throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(user("root").authorities(new SimpleGrantedAuthority(authority))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(provenanceService);
    }

    @Test
    void holdingBothGovernanceReadsStillDoesNotOpenTheAuditTrail() throws Exception {
        mockMvc.perform(get("/api/v1/audit-logs")
                        .with(user("governance").authorities(
                                new SimpleGrantedAuthority("SETTINGS:READ"),
                                new SimpleGrantedAuthority("ROLES:READ"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(provenanceService);
    }
}
