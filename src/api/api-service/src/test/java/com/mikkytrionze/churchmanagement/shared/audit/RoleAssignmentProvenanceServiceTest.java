package com.mikkytrionze.churchmanagement.shared.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * T103 — the local {@code USER_ROLE_ASSIGNED} trail: written only on assignment, read as
 * VERIFIED only for an independent actor, and query-filtered before pagination.
 */
@ExtendWith(MockitoExtension.class)
class RoleAssignmentProvenanceServiceTest {

    @Mock private AuditLogRepository auditLogRepository;

    @InjectMocks private RoleAssignmentProvenanceService service;

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void assignmentWritesOneSuccessRowWithTheMdcCorrelationAndActor() {
        MDC.put("correlationId", "corr-1");

        service.recordAssigned(100L, "admin-a", 200L);

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        AuditLogEntity row = captor.getValue();
        assertThat(row.getId()).isNotBlank();
        assertThat(row.getAction()).isEqualTo(RoleAssignmentProvenanceService.ACTION);
        assertThat(row.getResourceType()).isEqualTo("USER");
        assertThat(row.getResourceId()).isEqualTo("200");
        assertThat(row.getActorUserId()).isEqualTo(100L);
        assertThat(row.getActorUsername()).isEqualTo("admin-a");
        assertThat(row.getOutcome()).isEqualTo("SUCCESS");
        assertThat(row.getCorrelationId()).isEqualTo("corr-1");
        assertThat(row.getOccurredAt()).isNotNull();
    }

    @Test
    void assignmentWithoutACorrelationGeneratesOneAndUsesUnknownForABlankActor() {
        service.recordAssigned(null, "  ", 201L);

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(auditLogRepository).save(captor.capture());
        assertThat(captor.getValue().getCorrelationId()).isNotBlank();
        assertThat(UUID.fromString(captor.getValue().getCorrelationId())).isNotNull();
        assertThat(captor.getValue().getActorUsername()).isEqualTo("unknown");
    }

    @Test
    void aNullTargetWritesNoAssignmentRow() {
        service.recordAssigned(100L, "admin-a", null);

        verify(auditLogRepository, never()).save(any());
    }

    @Test
    void nullOrEmptyHoldersProduceAnEmptyProvenanceMap() {
        assertThat(service.provenanceFor(null)).isEmpty();
        assertThat(service.provenanceFor(List.of())).isEmpty();
    }

    @Test
    void onlyAnIndependentAssignmentRowIsVerified() {
        when(auditLogRepository.findByActionAndResourceIdIn(any(), any()))
                .thenReturn(List.of(
                        AuditLogEntity.builder().resourceId("10").actorUserId(1L).build(),
                        AuditLogEntity.builder().resourceId("11").actorUserId(11L).build(),
                        AuditLogEntity.builder().resourceId("12").actorUserId(null).build(),
                        AuditLogEntity.builder().resourceId(null).actorUserId(1L).build()));

        Map<String, String> provenance = service.provenanceFor(Arrays.asList(10L, 11L, 12L, 13L, null));

        assertThat(provenance)
                .containsEntry("10", RoleAssignmentProvenanceService.VERIFIED)
                .containsEntry("11", RoleAssignmentProvenanceService.UNVERIFIED)
                .containsEntry("12", RoleAssignmentProvenanceService.UNVERIFIED)
                .containsEntry("13", RoleAssignmentProvenanceService.UNVERIFIED)
                .doesNotContainKey("null");
    }

    @Test
    void allHoldersStartUnverifiedWhenNoRowsExist() {
        when(auditLogRepository.findByActionAndResourceIdIn(any(), any())).thenReturn(List.of());

        assertThat(service.provenanceFor(List.of(10L, 10L, 11L)))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "10", RoleAssignmentProvenanceService.UNVERIFIED,
                        "11", RoleAssignmentProvenanceService.UNVERIFIED));
    }

    @Test
    void searchMapsBlankFiltersToNullAndTargetToResourceIdBeforePagination() {
        Pageable pageable = PageRequest.of(0, 20);
        Page<AuditLogEntity> expected = new PageImpl<>(List.of(), pageable, 0);
        when(auditLogRepository.search(isNull(), isNull(), isNull(), isNull(), isNull(), any())).thenReturn(expected);

        assertThat(service.search("  ", null, null, " ", pageable)).isSameAs(expected);
    }

    @Test
    void searchPassesTrimmedFiltersAndTheTargetResourceId() {
        Pageable pageable = PageRequest.of(0, 20);
        Page<AuditLogEntity> expected = new PageImpl<>(List.of(), pageable, 0);
        when(auditLogRepository.search("USER_ROLE_ASSIGNED", 7L, "9", "USER", "corr-9", pageable))
                .thenReturn(expected);

        assertThat(service.search(" USER_ROLE_ASSIGNED ", 7L, 9L, " corr-9 ", pageable)).isSameAs(expected);
    }
}
