package com.mikkytrionze.churchmanagement.shared.audit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * T081 Round 6: pins the two remaining single sides — the null-username
 * fallback at line 46 and the null-filter pass-through at line 98 of
 * {@link RoleAssignmentProvenanceService}.
 */
class CovPushRound6ProvenanceTest {

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void recordAssignedNullUsernameFallsBackToUnknown() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        RoleAssignmentProvenanceService service = new RoleAssignmentProvenanceService(repository);
        MDC.put("correlationId", "cid-7");

        service.recordAssigned(9L, null, 3L);

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(repository).save(captor.capture());
        assertEquals(RoleAssignmentProvenanceService.ACTION, captor.getValue().getAction());
        assertEquals("3", captor.getValue().getResourceId());
        assertEquals("unknown", captor.getValue().getActorUsername());
        assertEquals("cid-7", captor.getValue().getCorrelationId());
    }

    @Test
    void searchNullFiltersBecomeNull() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        when(repository.search(any(), any(), any(), any(), any(), any()))
                .thenReturn(Page.empty());
        RoleAssignmentProvenanceService service = new RoleAssignmentProvenanceService(repository);

        service.search(null, null, null, null, Pageable.unpaged());

        verify(repository).search(isNull(), isNull(), isNull(), isNull(), isNull(),
                eq(Pageable.unpaged()));
    }
}
