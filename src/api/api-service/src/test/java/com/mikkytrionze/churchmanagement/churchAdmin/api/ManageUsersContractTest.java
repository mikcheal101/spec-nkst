package com.mikkytrionze.churchmanagement.churchAdmin.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Manage Users contract guard (US5, FR-023, SC-015).
 * The Manage Users surface has no dedicated controller in api-service.
 * The host module keeps this test next to the other churchAdmin
 * contract tests. It locks the checked-in contract file.
 * Role assign plus revoke, status, and credential reset stay.
 * Direct Permissions stays out. Route shapes below mirror
 * auth-service UserGovernanceController exactly.
 */
class ManageUsersContractTest {

    private static String contractText() throws IOException {
        Path start = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        Path current = start;
        for (int depth = 0; depth < 8; depth++) {
            Path candidate = current.resolve("specs/025-portal-ux-leadership-fixes/contracts/manage-users.openapi.yaml");
            if (Files.isRegularFile(candidate)) {
                return Files.readString(candidate, StandardCharsets.UTF_8);
            }
            Path parent = current.getParent();
            if (parent == null || parent.equals(current)) {
                break;
            }
            current = parent;
        }
        throw new IOException("Manage Users contract file not found from " + start);
    }

    @Test
    void roleAssignmentContractExists() throws Exception {
        String contract = contractText();
        assertTrue(contract.contains("/api/v1/users/{id}/roles/{role}"), "role path is present");
        assertTrue(contract.contains("post:"), "role assign method is present");
        assertTrue(contract.contains("Assign role from dropdown"), "role purpose is present");
        assertTrue(contract.contains("403"), "role denial code is present");
    }

    @Test
    void roleRevocationContractExists() throws Exception {
        String contract = contractText();
        assertTrue(contract.contains("/api/v1/users/{id}/roles/{role}"), "role revoke path is present");
        assertTrue(contract.contains("delete:"), "role revoke method is present");
        assertTrue(contract.contains("403"), "revoke denial code is present");
    }

    @Test
    void statusChangeContractExists() throws Exception {
        String contract = contractText();
        assertTrue(contract.contains("/api/v1/users/{id}/status"), "status path is present");
        assertTrue(contract.contains("patch:"), "status method is present");
        assertTrue(contract.contains("ACTIVE"), "active status is present");
        assertTrue(contract.contains("DISABLED"), "disabled status is present");
        assertTrue(contract.contains("403"), "status denial code is present");
    }

    @Test
    void credentialResetContractExists() throws Exception {
        String contract = contractText();
        assertTrue(contract.contains("/api/v1/users/{id}/credential/reset"), "reset path is present");
        assertTrue(contract.contains("post:"), "reset method is present");
        assertTrue(contract.contains("429"), "reset rate limit code is present");
        assertTrue(contract.contains("403"), "reset denial code is present");
        assertFalse(contract.contains("credentials/reset"), "plural reset path stays absent");
    }

    @Test
    void directPermissionsControlIsAbsent() throws Exception {
        String contract = contractText();
        assertFalse(contract.contains("/permissions"), "no direct permissions path exists");
        assertTrue(contract.contains("Direct Permissions absent"), "absence note is present");
    }
}
