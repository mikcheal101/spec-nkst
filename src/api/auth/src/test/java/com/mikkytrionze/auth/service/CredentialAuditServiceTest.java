package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.user.application.service.CredentialAuditService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;

/**
 * T131. Credential/onboarding audit entries pass identifiers only; the facade never accepts or
 * forwards plaintext credentials.
 */
@ExtendWith(MockitoExtension.class)
class CredentialAuditServiceTest {

    @Mock AuditLogService auditLogService;
    @InjectMocks CredentialAuditService service;

    @Test
    void recordsAUserScopedEventWithoutMetadata() {
        service.record(CredentialAuditService.CREDENTIAL_ROTATED, 42L, "SUCCESS", null, 7L, "admin");

        verify(auditLogService).record(eq(CredentialAuditService.CREDENTIAL_ROTATED), eq("USER"),
                eq("42"), eq("SUCCESS"), isNull(), eq(7L), eq("admin"),
                isNull(), isNull(), isNull(), isNull());
    }

    @Test
    void recordsASystemScopedEventWithNullTarget() {
        service.record(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY, null, "SUCCESS", "SUMMARY",
                null, "system");

        verify(auditLogService).record(eq(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY),
                eq("USER"), isNull(), eq("SUCCESS"), eq("SUMMARY"), isNull(), eq("system"),
                isNull(), isNull(), isNull(), isNull());
    }

    @Test
    void recordsAUserScopedEventWithSafeMetadata() {
        service.record(CredentialAuditService.ONBOARDING_PROFILE_COMPLETED, 42L, "SUCCESS",
                "PROFILE_COMPLETE", 42L, "user", "{\"set\":[\"email\"]}");

        verify(auditLogService).record(eq(CredentialAuditService.ONBOARDING_PROFILE_COMPLETED),
                eq("USER"), eq("42"), eq("SUCCESS"), eq("PROFILE_COMPLETE"), eq(42L), eq("user"),
                isNull(), eq("{\"set\":[\"email\"]}"), isNull(), isNull());
    }

    @Test
    void recordsASystemScopedEventWithSafeMetadataAndNullTarget() {
        service.record(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY, null, "SUCCESS",
                "SUMMARY", null, "system", "{\"scanned\":1}");

        verify(auditLogService).record(eq(CredentialAuditService.CREDENTIAL_BACKFILL_SUMMARY),
                eq("USER"), isNull(), eq("SUCCESS"), eq("SUMMARY"), isNull(), eq("system"),
                isNull(), eq("{\"scanned\":1}"), isNull(), isNull());
    }
}
