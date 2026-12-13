package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
class SubChurchAdminAssignmentServiceImplTest {

    @Mock SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock ChurchRepository churchRepository;
    @Mock MemberRepository memberRepository;
    @Mock SecurityUtils securityUtils;
    @Mock SubChurchAdminAssignmentAuditService assignmentAuditService;
    @Mock ChurchAdminEventOutbox churchAdminEventOutbox;

    SubChurchAdminAssignmentServiceImpl service;

    Church parent;
    Church child;
    Church grandchild;
    Member assignee;

    @BeforeEach
    void setUp() {
        service = new SubChurchAdminAssignmentServiceImpl(assignmentRepository, churchRepository, memberRepository, securityUtils, assignmentAuditService, churchAdminEventOutbox);
        lenient().when(churchAdminEventOutbox.enqueueChurchAdminUpdated(anyBoolean(), anyLong(), anyLong())).thenReturn(55L);
        parent = Church.builder().id(1L).name("Parent").status("ACTIVE").build();
        child = Church.builder().id(2L).name("Child").status("ACTIVE").parentChurch(parent).build();
        grandchild = Church.builder().id(3L).name("Grandchild").status("ACTIVE").parentChurch(child).build();
        assignee = Member.builder().id(10L).userId(100L).firstName("A").lastName("B").church(child).build();
        lenient().when(securityUtils.getCurrentUserIdOrNull()).thenReturn(1L);
        lenient().when(securityUtils.hasChurchScope(anyLong(), anyBoolean())).thenReturn(true);
    }

    @Test
    void assign_rejectsManagedParentTarget() {
        when(churchRepository.findById(1L)).thenReturn(Optional.of(parent));
        assertThrows(AccessDeniedException.class, () -> service.assign(1L, new SubChurchAdminAssignmentRequest(100L, "r")));
        verifyNoInteractions(assignmentRepository);
    }

    @Test
    void assign_auditsDeniedManagedParentAttempt() {
        when(churchRepository.findById(1L)).thenReturn(Optional.of(parent));

        assertThrows(AccessDeniedException.class, () -> service.assign(1L, new SubChurchAdminAssignmentRequest(100L, "r")));

        verifyFailure("ASSIGN", "AUTHZ_FORBIDDEN");
        verifyNoInteractions(assignmentRepository);
    }

    @Test
    void assign_auditsDeletedOrMissingTargetAttempt() {
        when(churchRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.assign(999L, new SubChurchAdminAssignmentRequest(100L, "r")));

        verifyFailure("ASSIGN", "TARGET_NOT_FOUND");
        verifyNoInteractions(assignmentRepository);
    }

    @Test
    void assign_auditsArchivedTargetAttempt() {
        Church archived = Church.builder().id(2L).name("Archived").status("ARCHIVED").parentChurch(parent).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(archived));

        assertThrows(IllegalArgumentException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        verifyFailure("ASSIGN", "TARGET_INACTIVE");
        verifyNoInteractions(assignmentRepository);
    }

    @Test
    void assign_auditsInactiveTargetAttempt() {
        Church inactive = Church.builder().id(2L).name("Inactive").status("INACTIVE").parentChurch(parent).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(inactive));

        assertThrows(IllegalArgumentException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        verifyFailure("ASSIGN", "TARGET_INACTIVE");
        verifyNoInteractions(assignmentRepository);
    }

    @Test
    void assign_auditsMissingAssigneeAttempt() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        verifyFailure("ASSIGN", "ASSIGNEE_NOT_FOUND");
        verifyNoInteractions(assignmentRepository);
    }

    @Test
    void assign_auditsIneligibleAssigneeAttempt() {
        Member deleted = Member.builder().id(10L).userId(100L).deleted(true).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(deleted));

        assertThrows(IllegalArgumentException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        verifyFailure("ASSIGN", "ASSIGNEE_INELIGIBLE");
        verifyNoInteractions(assignmentRepository);
    }

    @Test
    void assign_auditsInvalidRequestAttempt() {
        assertThrows(IllegalArgumentException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(null, "r")));

        verifyFailure("ASSIGN", "VALIDATION_FAILED");
        verifyNoInteractions(churchRepository, assignmentRepository);
    }

    @Test
    void assign_auditsDeniedSubmitTimeScopeAttempt_targetMovedOutsideHierarchy() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        doThrow(new AccessDeniedException("Church scope denied")).when(securityUtils).assertCanManageSubChurchTarget(2L);

        assertThrows(AccessDeniedException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        verifyFailure("ASSIGN", "AUTHZ_FORBIDDEN");
        verifyNoInteractions(assignmentRepository, memberRepository);
    }

    @Test
    void assign_rejectsDuplicateActiveAssignment() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 100L, SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));
        assertEquals("ASSIGNMENT_DUPLICATE", ex.getCode());
        verify(assignmentRepository, never()).save(any());
        verifyFailure("ASSIGN", "ASSIGNMENT_DUPLICATE");
    }

    @Test
    void assign_enforcesSubmitTimeScopeCheck() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        doThrow(new AccessDeniedException("denied")).when(securityUtils).assertCanManageSubChurchTarget(2L);
        assertThrows(AccessDeniedException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));
        verify(assignmentRepository, never()).save(any());
        verifyFailure("ASSIGN", "AUTHZ_FORBIDDEN");
    }

    @Test
    void change_rejectsStaleOrMissingAssignment() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(99L, 2L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.change(2L, 99L, new SubChurchAdminAssignmentRequest(101L, "r")));
        verifyFailure("REASSIGN", "ASSIGNMENT_NOT_FOUND");
    }

    @Test
    void change_rejectsInactiveAssignment() {
        SubChurchAdminAssignment existing = SubChurchAdminAssignment.builder().id(5L).church(child).assigneeUserId(100L).assigneeMemberId(10L).status(SubChurchAdminAssignment.Status.REMOVED).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(5L, 2L)).thenReturn(Optional.of(existing));
        ConflictException ex = assertThrows(ConflictException.class, () -> service.change(2L, 5L, new SubChurchAdminAssignmentRequest(101L, "r")));
        assertEquals("ASSIGNMENT_NOT_ACTIVE", ex.getCode());
        verifyFailure("REASSIGN", "ASSIGNMENT_NOT_ACTIVE");
    }

    @Test
    void remove_rejectsInactiveAssignment() {
        SubChurchAdminAssignment existing = SubChurchAdminAssignment.builder().id(5L).church(child).assigneeUserId(100L).assigneeMemberId(10L).status(SubChurchAdminAssignment.Status.SUPERSEDED).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(5L, 2L)).thenReturn(Optional.of(existing));
        ConflictException ex = assertThrows(ConflictException.class, () -> service.remove(2L, 5L));
        assertEquals("ASSIGNMENT_NOT_ACTIVE", ex.getCode());
        verifyFailure("REMOVE", "ASSIGNMENT_NOT_ACTIVE");
    }

    @Test
    void remove_auditsMissingAssignmentAttempt() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(99L, 2L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.remove(2L, 99L));

        verifyFailure("REMOVE", "ASSIGNMENT_NOT_FOUND");
    }

    @Test
    void assign_allowsDescendantSubChurchTargetAndDescendantMember() {
        Member descendantAssignee = assignee.toBuilder().id(11L).userId(101L).church(grandchild).build();
        when(churchRepository.findById(3L)).thenReturn(Optional.of(grandchild));
        when(memberRepository.findByUserId(101L)).thenReturn(Optional.of(descendantAssignee));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(3L, 101L, SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(false);
        when(assignmentRepository.saveAndFlush(any(SubChurchAdminAssignment.class))).thenAnswer(i -> { SubChurchAdminAssignment a = i.getArgument(0); a.setId(77L); return a; });
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(1L);

        var resp = service.assign(3L, new SubChurchAdminAssignmentRequest(101L, "r"));
        assertEquals(3L, resp.getChurchId());
        assertEquals(101L, resp.getAssigneeUserId());
        verify(securityUtils).assertCanManageSubChurchTarget(3L);
        verify(assignmentAuditService, times(1)).recordSuccess(argThat(a -> "SUCCESS".equals(a.outcome())));
        verify(assignmentAuditService, times(1)).recordSuccess(any());
        verify(assignmentAuditService, never()).recordFailure(any());
    }

    @Test
    void assign_rejectsAssigneeOutsideTargetChurchSubtree() {
        Member ancestorMember = assignee.toBuilder().id(12L).userId(102L).church(parent).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(churchRepository.findById(1L)).thenReturn(Optional.of(parent));
        when(memberRepository.findByUserId(102L)).thenReturn(Optional.of(ancestorMember));

        assertThrows(AccessDeniedException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(102L, "r")));

        verifyFailure("ASSIGN", "AUTHZ_FORBIDDEN");
        verifyNoInteractions(assignmentRepository, churchAdminEventOutbox);
    }

    @Test
    void assign_enqueuesRoleEventsAndDispatchesOnlyAfterCommit() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 100L, SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(false);
        when(assignmentRepository.saveAndFlush(any(SubChurchAdminAssignment.class))).thenAnswer(i -> {
            SubChurchAdminAssignment a = i.getArgument(0);
            a.setId(77L);
            return a;
        });
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(true, 2L, 100L)).thenReturn(55L);

        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r"));

            verify(churchAdminEventOutbox, never()).dispatch(anyLong());
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(churchAdminEventOutbox, times(1)).dispatch(55L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    @Test
    void assign_outboxEnqueueFailureFailsMutationAndDoesNotDispatch() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 100L, SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(false);
        when(assignmentRepository.saveAndFlush(any(SubChurchAdminAssignment.class))).thenAnswer(i -> {
            SubChurchAdminAssignment a = i.getArgument(0);
            a.setId(77L);
            return a;
        });
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(true, 2L, 100L))
                .thenThrow(new IllegalStateException("outbox unavailable"));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertEquals("outbox unavailable", ex.getMessage());
        verify(churchAdminEventOutbox, never()).dispatch(anyLong());
    }

    @Test
    void list_enforcesSubmitTimeScopeCheck() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        doThrow(new AccessDeniedException("denied")).when(securityUtils).assertCanManageSubChurchTarget(2L);
        assertThrows(AccessDeniedException.class, () -> service.list(2L));
        verify(assignmentRepository, never()).findByChurchIdOrderByCreatedAtDesc(anyLong());
        verifyFailure("LIST", "AUTHZ_FORBIDDEN");
    }

    @Test
    void assign_duplicateRace_mapsToConflictAndNoPartialSuccess() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 100L, SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(1L);
        when(assignmentRepository.saveAndFlush(any(SubChurchAdminAssignment.class))).thenThrow(new org.springframework.dao.DataIntegrityViolationException("uk_scaa_active_church_assignee"));

        ConflictException ex = assertThrows(ConflictException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));
        assertEquals("ASSIGNMENT_DUPLICATE", ex.getCode());
        verifyFailure("ASSIGN", "ASSIGNMENT_DUPLICATE");
    }

    private void verifyFailure(String action, String reasonCode) {
        verify(assignmentAuditService, times(1)).recordFailure(argThat(a ->
                "FAILURE".equals(a.outcome()) && reasonCode.equals(a.reasonCode()) && action.equals(a.action())));
        verify(assignmentAuditService, times(1)).recordFailure(any());
        verify(assignmentAuditService, never()).recordSuccess(any());
    }
}
