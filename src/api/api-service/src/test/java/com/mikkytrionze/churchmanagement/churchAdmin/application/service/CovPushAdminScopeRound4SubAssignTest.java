package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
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
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class CovPushAdminScopeRound4SubAssignTest {

    @Mock
    private SubChurchAdminAssignmentRepository assignmentRepository;

    @Mock
    private ChurchRepository churchRepository;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private SecurityUtils securityUtils;

    @Mock
    private SubChurchAdminAssignmentAuditService assignmentAuditService;

    @Mock
    private ChurchAdminEventOutbox churchAdminEventOutbox;

    private SubChurchAdminAssignmentServiceImpl service;
    private Church parent;
    private Church child;
    private Church grandchild;
    private Member assignee;

    @BeforeEach
    void setUp() {
        service = new SubChurchAdminAssignmentServiceImpl(assignmentRepository, churchRepository,
                memberRepository, securityUtils, assignmentAuditService, churchAdminEventOutbox);
        lenient().when(churchAdminEventOutbox.enqueueChurchAdminUpdated(anyBoolean(), anyLong(), anyLong()))
                .thenReturn(55L);
        parent = Church.builder().id(1L).name("Parent").status("ACTIVE").build();
        child = Church.builder().id(2L).name("Child").status("ACTIVE").parentChurch(parent).build();
        grandchild = Church.builder().id(3L).name("Grandchild").status("ACTIVE").parentChurch(child).build();
        assignee = Member.builder().id(10L).userId(100L).firstName("A").lastName("B").church(child).build();
        lenient().when(securityUtils.getCurrentUserIdOrNull()).thenReturn(1L);
        lenient().when(securityUtils.hasChurchScope(anyLong(), anyBoolean())).thenReturn(true);
    }

    @Test
    void change_rejectsReassignmentToSameActiveAssignee() {
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(50L, 2L))
                .thenReturn(Optional.of(assignment(50L, 100L, 10L)));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.change(2L, 50L, new SubChurchAdminAssignmentRequest(100L, "rotate")));

        assertEquals("ASSIGNMENT_DUPLICATE", ex.getCode());
        verify(assignmentAuditService).recordFailure(any());
    }

    @Test
    void change_rejectsDifferentActiveAssigneeAsDuplicate() {
        Member newcomer = Member.builder().id(11L).userId(101L).church(child).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(50L, 2L))
                .thenReturn(Optional.of(assignment(50L, 100L, 10L)));
        when(memberRepository.findByUserId(101L)).thenReturn(Optional.of(newcomer));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 101L,
                SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.change(2L, 50L, new SubChurchAdminAssignmentRequest(101L, "rotate")));

        assertEquals("ASSIGNMENT_DUPLICATE", ex.getCode());
    }

    @Test
    void change_mapsWriteRaceToDuplicateConflict() {
        SubChurchAdminAssignment existing = assignment(50L, 100L, 10L);
        Member newcomer = Member.builder().id(11L).userId(101L).church(child).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(assignmentRepository.findByIdAndChurchId(50L, 2L)).thenReturn(Optional.of(existing));
        when(memberRepository.findByUserId(101L)).thenReturn(Optional.of(newcomer));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 101L,
                SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(false);
        when(assignmentRepository.saveAndFlush(any(SubChurchAdminAssignment.class)))
                .thenReturn(existing)
                .thenThrow(new DataIntegrityViolationException("unique scope"));

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.change(2L, 50L, new SubChurchAdminAssignmentRequest(101L, "rotate")));

        assertEquals("ASSIGNMENT_DUPLICATE", ex.getCode());
    }

    @Test
    void assign_rejectsNullRequest() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.assign(2L, null));

        assertEquals("assigneeUserId is required", ex.getMessage());
        verifyNoInteractions(churchRepository, assignmentRepository);
    }

    @Test
    void assign_rejectsMemberWithNullUserId() {
        Member orphan = Member.builder().id(10L).firstName("A").lastName("B").church(child).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(orphan));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertTrue(ex.getMessage().contains("linked userId"));
    }

    @Test
    void assign_rejectsMemberOutsideTargetSubtree() {
        Member drifter = Member.builder().id(10L).userId(100L).firstName("A").lastName("B").build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(drifter));

        org.springframework.security.access.AccessDeniedException ex = assertThrows(
                org.springframework.security.access.AccessDeniedException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertTrue(ex.getMessage().contains("target church scope"));
    }

    @Test
    void assign_acceptsGrandchildAssigneeViaAncestorWalk() {
        Member deep = Member.builder().id(12L).userId(102L).church(grandchild).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(churchRepository.findById(3L)).thenReturn(Optional.of(grandchild));
        when(memberRepository.findByUserId(102L)).thenReturn(Optional.of(deep));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 102L,
                SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(false);
        when(assignmentRepository.saveAndFlush(any(SubChurchAdminAssignment.class)))
                .thenAnswer(invocation -> {
                    SubChurchAdminAssignment row = invocation.getArgument(0);
                    row.setId(51L);
                    return row;
                });

        var response = service.assign(2L, new SubChurchAdminAssignmentRequest(102L, "cover"));

        assertEquals(51L, response.getAssignmentId());
        assertEquals(2L, response.getChurchId());
        assertEquals(102L, response.getAssigneeUserId());
        assertEquals("ACTIVE", response.getStatus());
    }

    @Test
    void assign_treatsNullStatusTargetAsActive() {
        Church unstatused = Church.builder().id(2L).name("Null").parentChurch(parent).status(null).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(unstatused));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertTrue(ex.getMessage().contains("Eligible assignee not found"));
        verifyNoInteractions(assignmentRepository);
    }

    private SubChurchAdminAssignment assignment(Long id, Long userId, Long memberId) {
        SubChurchAdminAssignment row = SubChurchAdminAssignment.builder()
                .church(child).assigneeUserId(userId).assigneeMemberId(memberId)
                .status(SubChurchAdminAssignment.Status.ACTIVE)
                .actionType(SubChurchAdminAssignment.ActionType.ASSIGN).build();
        row.setId(id);
        return row;
    }
}
