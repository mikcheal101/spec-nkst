package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.gateway.ChurchAdminEventPublisher;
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

@ExtendWith(MockitoExtension.class)
class SubChurchAdminAssignmentServiceImplTest {

    @Mock SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock ChurchRepository churchRepository;
    @Mock MemberRepository memberRepository;
    @Mock SecurityUtils securityUtils;
    @Mock SubChurchAdminAssignmentAuditService assignmentAuditService;
    @Mock ChurchAdminEventPublisher churchAdminEventPublisher;

    SubChurchAdminAssignmentServiceImpl service;

    Church parent;
    Church child;
    Church grandchild;
    Member assignee;

    @BeforeEach
    void setUp() {
        service = new SubChurchAdminAssignmentServiceImpl(assignmentRepository, churchRepository, memberRepository, securityUtils, assignmentAuditService, churchAdminEventPublisher);
        parent = Church.builder().id(1L).name("Parent").status("ACTIVE").build();
        child = Church.builder().id(2L).name("Child").status("ACTIVE").parentChurch(parent).build();
        grandchild = Church.builder().id(3L).name("Grandchild").status("ACTIVE").parentChurch(child).build();
        assignee = Member.builder().id(10L).userId(100L).firstName("A").lastName("B").church(child).build();
    }

    @Test
    void assign_rejectsManagedParentTarget() {
        when(churchRepository.findById(1L)).thenReturn(Optional.of(parent));
        assertThrows(AccessDeniedException.class, () -> service.assign(1L, new SubChurchAdminAssignmentRequest(100L, "r")));
        verifyNoInteractions(assignmentRepository);
    }

    @Test
    void assign_rejectsDuplicateActiveAssignment() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 100L, SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));
        assertEquals("ASSIGNMENT_DUPLICATE", ex.getCode());
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    void assign_enforcesSubmitTimeScopeCheck() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        doThrow(new AccessDeniedException("denied")).when(securityUtils).assertCanManageSubChurchTarget(2L);
        assertThrows(AccessDeniedException.class, () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    void change_rejectsStaleOrMissingAssignment() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(99L, 2L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.change(2L, 99L, new SubChurchAdminAssignmentRequest(101L, "r")));
    }

    @Test
    void change_rejectsInactiveAssignment() {
        SubChurchAdminAssignment existing = SubChurchAdminAssignment.builder().id(5L).church(child).assigneeUserId(100L).assigneeMemberId(10L).status(SubChurchAdminAssignment.Status.REMOVED).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(5L, 2L)).thenReturn(Optional.of(existing));
        ConflictException ex = assertThrows(ConflictException.class, () -> service.change(2L, 5L, new SubChurchAdminAssignmentRequest(101L, "r")));
        assertEquals("ASSIGNMENT_NOT_ACTIVE", ex.getCode());
    }

    @Test
    void remove_rejectsInactiveAssignment() {
        SubChurchAdminAssignment existing = SubChurchAdminAssignment.builder().id(5L).church(child).assigneeUserId(100L).assigneeMemberId(10L).status(SubChurchAdminAssignment.Status.SUPERSEDED).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(5L, 2L)).thenReturn(Optional.of(existing));
        ConflictException ex = assertThrows(ConflictException.class, () -> service.remove(2L, 5L));
        assertEquals("ASSIGNMENT_NOT_ACTIVE", ex.getCode());
    }

    @Test
    void assign_allowsDescendantSubChurchTarget() {
        when(churchRepository.findById(3L)).thenReturn(Optional.of(grandchild));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(3L, 100L, SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(false);
        when(assignmentRepository.saveAndFlush(any(SubChurchAdminAssignment.class))).thenAnswer(i -> { SubChurchAdminAssignment a = i.getArgument(0); a.setId(77L); return a; });
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(1L);

        var resp = service.assign(3L, new SubChurchAdminAssignmentRequest(100L, "r"));
        assertEquals(3L, resp.getChurchId());
        assertEquals(100L, resp.getAssigneeUserId());
        verify(securityUtils).assertCanManageSubChurchTarget(3L);
    }

    @Test
    void list_enforcesSubmitTimeScopeCheck() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        doThrow(new AccessDeniedException("denied")).when(securityUtils).assertCanManageSubChurchTarget(2L);
        assertThrows(AccessDeniedException.class, () -> service.list(2L));
        verify(assignmentRepository, never()).findByChurchIdOrderByCreatedAtDesc(anyLong());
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
        verify(assignmentAuditService).record(argThat(a -> "FAILURE".equals(a.outcome()) && "ASSIGNMENT_DUPLICATE".equals(a.reasonCode())));
    }
}
