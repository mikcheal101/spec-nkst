package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

/**
 * T070 - self-assignment and out-of-scope assignees are denied with 403
 * AUTHZ_FORBIDDEN before any assignment row is written.
 */
@ExtendWith(MockitoExtension.class)
class SubChurchAdminAssignmentScopeTest {

    @Mock SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock ChurchRepository churchRepository;
    @Mock MemberRepository memberRepository;
    @Mock SecurityUtils securityUtils;
    @Mock SubChurchAdminAssignmentAuditService assignmentAuditService;
    @Mock ChurchAdminEventOutbox churchAdminEventOutbox;

    SubChurchAdminAssignmentServiceImpl service;

    Church parent;
    Church child;
    Member assignee;

    @BeforeEach
    void setUp() {
        service = new SubChurchAdminAssignmentServiceImpl(assignmentRepository,
                churchRepository, memberRepository, securityUtils,
                assignmentAuditService, churchAdminEventOutbox);
        parent = Church.builder().id(1L).name("Parent").status("ACTIVE").build();
        child = Church.builder().id(2L).name("Child").status("ACTIVE")
                .parentChurch(parent).build();
        assignee = Member.builder().id(10L).userId(100L).firstName("A")
                .lastName("B").church(child).build();
        lenient().when(securityUtils.getCurrentUserIdOrNull()).thenReturn(1L);
        lenient().when(securityUtils.hasChurchScope(anyLong(), anyBoolean()))
                .thenReturn(true);
    }

    @Test
    void assign_rejectsSelfAssignmentWithNoWrite() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(100L);

        assertThrows(AccessDeniedException.class, () -> service.assign(2L,
                new SubChurchAdminAssignmentRequest(100L, "r")));

        verifyFailure("ASSIGN", "AUTHZ_FORBIDDEN");
        verify(assignmentRepository, never()).save(any());
        verify(assignmentRepository, never()).saveAndFlush(any());
        verifyNoInteractions(churchAdminEventOutbox);
    }

    @Test
    void assign_rejectsAssigneeOutsideCallerScopeWithNoWrite() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(securityUtils.hasChurchScope(eq(2L), eq(true))).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.assign(2L,
                new SubChurchAdminAssignmentRequest(100L, "r")));

        verifyFailure("ASSIGN", "AUTHZ_FORBIDDEN");
        verify(assignmentRepository, never()).save(any());
        verify(assignmentRepository, never()).saveAndFlush(any());
        verifyNoInteractions(churchAdminEventOutbox);
    }

    @Test
    void change_rejectsSelfAssignmentWithNoWrite() {
        SubChurchAdminAssignment existing = SubChurchAdminAssignment.builder()
                .id(5L).church(child).assigneeUserId(100L).assigneeMemberId(10L)
                .status(SubChurchAdminAssignment.Status.ACTIVE).build();
        Member self = assignee.toBuilder().id(11L).userId(101L).church(child).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(5L, 2L))
                .thenReturn(Optional.of(existing));
        when(memberRepository.findByUserId(101L)).thenReturn(Optional.of(self));
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(101L);

        assertThrows(AccessDeniedException.class, () -> service.change(2L, 5L,
                new SubChurchAdminAssignmentRequest(101L, "r")));

        verifyFailure("REASSIGN", "AUTHZ_FORBIDDEN");
        verify(assignmentRepository, never()).saveAndFlush(any());
        verifyNoInteractions(churchAdminEventOutbox);
    }

    private void verifyFailure(String action, String reasonCode) {
        verify(assignmentAuditService).recordFailure(argThat(a ->
                "FAILURE".equals(a.outcome()) && reasonCode.equals(a.reasonCode())
                        && action.equals(a.action())));
        verify(assignmentAuditService, never()).recordSuccess(any());
    }
}
