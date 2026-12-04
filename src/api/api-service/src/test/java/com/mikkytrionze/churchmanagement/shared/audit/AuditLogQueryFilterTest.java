package com.mikkytrionze.churchmanagement.shared.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class AuditLogQueryFilterTest {

    @Mock
    private AuditLogRepository repository;

    @InjectMocks
    private RoleAssignmentProvenanceService service;

    private final Pageable pageable = PageRequest.of(0, 20);

    @Test
    void controllerForwardsEveryFilterToTheDatabaseQuery() {
        AuditLogController controller = new AuditLogController(service);
        Page<AuditLogEntity> page = new PageImpl<>(
                List.of(AuditLogEntity.builder().id("1").build()), pageable, 1);
        when(repository.search(eq("USER_ROLE_ASSIGNED"), eq(4L), eq("7"),
                eq("USER"), eq("corr-1"), eq(pageable))).thenReturn(page);

        Page<AuditLogEntity> result = controller.list(" USER_ROLE_ASSIGNED ", 4L, 7L,
                " corr-1 ", pageable);

        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(repository).search("USER_ROLE_ASSIGNED", 4L, "7", "USER", "corr-1", pageable);
    }

    @Test
    void blankFiltersAreForwardedAsNull() {
        AuditLogController controller = new AuditLogController(service);
        when(repository.search(isNull(), isNull(), isNull(), isNull(), isNull(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        controller.list(" ", null, null, " ", pageable);

        verify(repository).search(null, null, null, null, null, pageable);
    }

    @Test
    void provenanceIsVerifiedOnlyForAnIndependentAssignmentRow() {
        when(repository.findByActionAndResourceIdIn(RoleAssignmentProvenanceService.ACTION,
                List.of("7", "8", "9"))).thenReturn(List.of(
                AuditLogEntity.builder().action(RoleAssignmentProvenanceService.ACTION)
                        .resourceId("7").actorUserId(4L).outcome("SUCCESS").build(),
                AuditLogEntity.builder().action(RoleAssignmentProvenanceService.ACTION)
                        .resourceId("8").actorUserId(8L).outcome("SUCCESS").build()));

        var provenance = service.provenanceFor(List.of(7L, 8L, 9L));

        assertThat(provenance).containsEntry("7", "VERIFIED")
                .containsEntry("8", "UNVERIFIED")
                .containsEntry("9", "UNVERIFIED");
    }
}
