package com.mikkytrionze.churchmanagement.shared.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

@ExtendWith(MockitoExtension.class)
class SecurityDenialAuditServiceTest {

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private TransactionStatus transactionStatus;

    @InjectMocks
    private SecurityDenialAuditService service;

    @BeforeEach
    void openTransaction() {
        when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    void writesExactlyOneDeniedRowWithActorAndCorrelationId() {
        var authentication = new UsernamePasswordAuthenticationToken("admin-a", "n/a");
        authentication.setDetails(Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MDC.put("correlationId", "corr-123");

        service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        AuditLogEntity row = captor.getValue();
        assertThat(row.getAction()).isEqualTo("MEMBER_READ");
        assertThat(row.getResourceType()).isEqualTo("MEMBER");
        assertThat(row.getResourceId()).isEqualTo("7");
        assertThat(row.getOutcome()).isEqualTo("DENIED");
        assertThat(row.getReasonCode()).isEqualTo("MEMBER_OUTSIDE_SCOPE");
        assertThat(row.getActorUserId()).isEqualTo(42L);
        assertThat(row.getActorUsername()).isEqualTo("admin-a");
        assertThat(row.getCorrelationId()).isEqualTo("corr-123");
        assertThat(row.getId()).isNotBlank();
    }

    @Test
    void repeatedIdenticalDenialsWithinTheWindowWriteOnce() {
        var authentication = new UsernamePasswordAuthenticationToken("admin-a", "n/a");
        authentication.setDetails(Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");
        service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        verify(auditLogRepository, org.mockito.Mockito.times(1)).save(any(AuditLogEntity.class));
    }

    @Test
    void differentActorOrResourceIsNotThrottled() {
        var first = new UsernamePasswordAuthenticationToken("admin-a", "n/a");
        first.setDetails(Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(first);
        service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");
        service.recordDenied("MEMBER_READ", "MEMBER", "8", "MEMBER_OUTSIDE_SCOPE");

        var second = new UsernamePasswordAuthenticationToken("admin-b", "n/a");
        second.setDetails(Map.of("uid", 43L));
        SecurityContextHolder.getContext().setAuthentication(second);
        service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE");

        verify(auditLogRepository, org.mockito.Mockito.times(3)).save(any(AuditLogEntity.class));
    }

    @Test
    void fallsBackToUnknownActorAndGeneratedCorrelationWhenUnresolved() {
        service.recordDenied(null, null, null, "SELF_TARGET_FORBIDDEN");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        AuditLogEntity row = captor.getValue();
        assertThat(row.getAction()).isEqualTo("SECURITY_DENIED");
        assertThat(row.getResourceType()).isEqualTo("UNKNOWN");
        assertThat(row.getActorUsername()).isEqualTo("unknown");
        assertThat(row.getCorrelationId()).isNotBlank();
    }

    @Test
    void auditFailureNeverMasksTheCallersDenial() {
        when(auditLogRepository.save(any(AuditLogEntity.class)))
                .thenThrow(new IllegalStateException("database unavailable"));

        assertThatCode(() -> service.recordDenied("MEMBER_READ", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE"))
                .doesNotThrowAnyException();
    }

    @Test
    void commitFailureNeverMasksTheCallersDenial() {
        doThrow(new IllegalStateException("commit failed"))
                .when(transactionManager).commit(any(TransactionStatus.class));

        assertThatCode(() -> service.recordDenied("MEMBER_DELETE", "MEMBER", "7", "MEMBER_OUTSIDE_SCOPE"))
                .doesNotThrowAnyException();
    }
}
