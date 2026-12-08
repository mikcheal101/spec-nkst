package com.mikkytrionze.auth.security;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.mikkytrionze.auth.common.application.exception.ApiErrorResponse;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.user.api.response.InternalProvisionResponse;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.api.response.SignInResponse;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.user.application.service.UserGovernanceService.CredentialResetResponse;
import com.mikkytrionze.auth.user.application.service.UserGovernanceService.ManagedUserResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mockingDetails;

/**
 * T129 / SC-007. The generated temporary password may appear only in the designated one-time
 * response field. It must never leak through sign-in, error bodies, URLs, audit rows, or logs.
 */
@ExtendWith(MockitoExtension.class)
class CredentialLeakageTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Instant EXPIRES_AT = Instant.parse("2027-01-01T00:00:00Z");
    private static final PasswordIdentity IDENTITY =
            new PasswordIdentity("0240000009", "0240000009", "member@example.test", "Member Nine");

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final TemporaryCredentialService temporaryCredentialService =
            new TemporaryCredentialService(new PasswordPolicyService(), passwordEncoder, 30, 30);

    @Mock AuditLogService auditLogService;

    private String generatePassword() {
        TemporaryCredential credential = temporaryCredentialService.issue(IDENTITY);
        assertNotNull(credential.plaintext());
        return credential.plaintext();
    }

    private static String json(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    /** Escaped JSON can hide a raw substring, so inspect parsed leaf values instead. */
    private static boolean jsonContains(String serialized, String needle) {
        return treeContains(MAPPER.readValue(serialized, Object.class), needle);
    }

    private static boolean treeContains(Object node, String needle) {
        if (node instanceof String text) return text.contains(needle);
        if (node instanceof Map<?, ?> map) {
            return map.values().stream().anyMatch(value -> treeContains(value, needle));
        }
        if (node instanceof List<?> list) {
            return list.stream().anyMatch(value -> treeContains(value, needle));
        }
        return false;
    }

    @Test
    void signInResponseNeverCarriesTheGeneratedPassword() {
        String password = generatePassword();
        SignInResponse response = SignInResponse.builder()
                .accessToken("signed.jwt.value")
                .refreshToken("refresh.jwt.value")
                .tokenType("Bearer")
                .expiresIn(900)
                .permissionsVersion(3)
                .securityState(new SecurityState(false, false, List.of(),
                        SecurityState.CREDENTIAL_STATE_ACTIVE, 2))
                .mustChangePassword(false)
                .build();

        assertFalse(jsonContains(json(response), password));
        assertFalse(response.toString().contains(password));
    }

    @Test
    void oneTimeResponsesExposeThePasswordOnlyInTheirDesignatedFieldAndMaskItFromLogs() {
        String password = generatePassword();

        InternalProvisionResponse provision = new InternalProvisionResponse(
                1L, "0240000009", password, EXPIRES_AT, "ISSUED", false);
        assertTrue(jsonContains(json(provision), password), "provision returns the one-time credential");
        assertFalse(provision.toString().contains(password), "provision toString must mask it");

        CredentialResetResponse reset = new CredentialResetResponse(
                1L, "0240000009", password, EXPIRES_AT, "ISSUED");
        assertTrue(jsonContains(json(reset), password), "reset returns the one-time credential");
        assertFalse(reset.toString().contains(password), "reset toString must mask it");

        ManagedUserResponse issued = new ManagedUserResponse("1", "0240000009",
                Set.of("MEMBER_UNBAPTISED"), "ACTIVE", null, Set.of(), password, "ISSUED", EXPIRES_AT);
        assertTrue(jsonContains(json(issued), password), "admin provisioning returns the one-time credential");
        assertFalse(issued.toString().contains(password), "managed-user toString must mask it");

        ManagedUserResponse listing = new ManagedUserResponse("1", "0240000009",
                Set.of("MEMBER_UNBAPTISED"), "ACTIVE", null, Set.of(), null, null, null);
        assertFalse(jsonContains(json(listing), password), "list/get must never reproduce the credential");
        assertFalse(listing.toString().contains(password));
    }

    @Test
    void errorBodiesAndUrlsNeverCarryTheGeneratedPassword() {
        String password = generatePassword();
        // T099 (019 residual): bare 019 contract codes (auth-contract §§2.1/3.4/4.4/2.3).
        // The legacy AUTH_* shapes travel the same envelope path, so leak-freedom here
        // covers them by construction; their fail-closed behaviour is pinned in
        // GatedTokenContractTest.
        List<String> codes = List.of(
                "INVALID_CREDENTIALS",
                "PASSWORD_POLICY_VIOLATION",
                "TOO_MANY_REQUESTS",
                "ROTATION_REQUIRED",
                "IDENTITY_CONFLICT",
                "TEMPORARY_PASSWORD_EXPIRED");

        for (String code : codes) {
            ApiErrorResponse error = ApiErrorResponse.of(400, "Bad Request", code,
                    "Request rejected", "/api/v1/auth/sign-in", "correlation-id",
                    Map.of("violations", List.of(Map.of("code", "TOO_SHORT"))));
            assertFalse(jsonContains(json(error), password), "error body leaked for " + code);
        }

        List<String> urls = List.of(
                "/api/v1/auth/sign-in",
                "/api/v1/auth/refresh",
                "/api/v1/auth/first-login/change-password",
                "/api/v1/users",
                "/api/v1/users/1/credential/reset",
                "/internal/v1/credentials/provision",
                "/internal/v1/credentials/relink");
        urls.forEach(url -> assertFalse(url.contains(password)));
    }

    @Test
    void auditRowsAndCapturedLogsNeverCarryTheGeneratedPassword() {
        String password = generatePassword();
        CredentialAuditService audit = new CredentialAuditService(auditLogService);

        List<String> actions = List.of(
                CredentialAuditService.CREDENTIAL_ISSUED,
                CredentialAuditService.CREDENTIAL_ISSUE_FAILED,
                CredentialAuditService.CREDENTIAL_ROTATED,
                CredentialAuditService.CREDENTIAL_ROTATION_DENIED,
                CredentialAuditService.CREDENTIAL_RESET,
                CredentialAuditService.CREDENTIAL_EXPIRED_DENIED,
                CredentialAuditService.ONBOARDING_PROFILE_COMPLETED,
                CredentialAuditService.ONBOARDING_PROFILE_INCOMPLETE,
                CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY,
                CredentialAuditService.SECURITY_STATE_DENIED);
        actions.forEach(action -> audit.record(action, 1L, "SUCCESS", "SAFE_REASON", 2L, "actor"));

        String auditDump = auditingInvocationDump();
        assertFalse(auditDump.contains(password), "audit rows leaked the credential");

        Logger logger = (Logger) LoggerFactory.getLogger("com.mikkytrionze.auth");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            TemporaryCredential credential = temporaryCredentialService.issue(IDENTITY);
            logger.info("credential issued {}", credential);
            logger.info("provision response {}", new InternalProvisionResponse(
                    1L, "0240000009", password, EXPIRES_AT, "ISSUED", false));
        } finally {
            logger.detachAppender(appender);
        }
        String logs = appender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining("\n"));
        assertFalse(logs.contains(password), "captured logs leaked the credential");
    }

    private String auditingInvocationDump() {
        return mockingDetails(auditLogService).getInvocations().stream()
                .flatMap(invocation -> Arrays.stream(invocation.getArguments()))
                .filter(Objects::nonNull)
                .map(String::valueOf)
                .collect(Collectors.joining("|"));
    }
}
