package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Optional;
import org.slf4j.MDC;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CovPushAdminScopeRound4SubAssignEdgeTest {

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

    @BeforeEach
    void setUp() {
        service = new SubChurchAdminAssignmentServiceImpl(assignmentRepository, churchRepository,
                memberRepository, securityUtils, assignmentAuditService, churchAdminEventOutbox);
        lenient().when(churchAdminEventOutbox.enqueueChurchAdminUpdated(anyBoolean(), anyLong(), anyLong()))
                .thenReturn(55L);
        parent = Church.builder().id(1L).name("Parent").status("ACTIVE").build();
        child = Church.builder().id(2L).name("Child").status("ACTIVE").parentChurch(parent).build();
        lenient().when(securityUtils.getCurrentUserIdOrNull()).thenReturn(1L);
        lenient().when(securityUtils.hasChurchScope(anyLong(), anyBoolean())).thenReturn(true);
    }

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void assign_stillThrowsOriginalWhenFailureAuditFails() {
        doThrow(new RuntimeException("audit down")).when(assignmentAuditService).recordFailure(any());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> service.assign(999L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertTrue(ex.getMessage().contains("Church not found with id: 999"));
        verify(assignmentAuditService).recordFailure(any());
    }

    @Test
    void assign_rejectsNullOutboxId() {
        Member assignee = Member.builder().id(10L).userId(100L).church(child).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 100L,
                SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(false);
        when(assignmentRepository.saveAndFlush(any(SubChurchAdminAssignment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(churchAdminEventOutbox.enqueueChurchAdminUpdated(anyBoolean(), anyLong(), anyLong()))
                .thenReturn(null);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertTrue(ex.getMessage().contains("did not return an id"));
    }

    @Test
    void assign_generatesUuidCorrelationIdForBlankMdc() {
        MDC.put("correlationId", "   ");
        Member assignee = Member.builder().id(10L).userId(100L).church(child).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));
        when(assignmentRepository.existsByChurchIdAndAssigneeUserIdAndStatus(2L, 100L,
                SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(false);
        when(assignmentRepository.saveAndFlush(any(SubChurchAdminAssignment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r"));

        ArgumentCaptor<SubChurchAdminAssignment> saved =
                ArgumentCaptor.forClass(SubChurchAdminAssignment.class);
        verify(assignmentRepository).saveAndFlush(saved.capture());
        assertNotNull(saved.getValue().getCorrelationId());
        assertNotEquals("   ", saved.getValue().getCorrelationId());
        assertEquals(36, saved.getValue().getCorrelationId().length());
    }

    @Test
    void assign_rejectsCyclicHierarchyAsIneligible() {
        Church sideA = Church.builder().id(10L).name("A").status("ACTIVE").build();
        Church sideB = Church.builder().id(11L).name("B").status("ACTIVE").build();
        sideA.setParentChurch(sideB);
        sideB.setParentChurch(sideA);
        Member looped = Member.builder().id(12L).userId(102L).church(sideA).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(churchRepository.findById(10L)).thenReturn(Optional.of(sideA));
        when(churchRepository.findById(11L)).thenReturn(Optional.of(sideB));
        when(memberRepository.findByUserId(102L)).thenReturn(Optional.of(looped));

        org.springframework.security.access.AccessDeniedException ex = assertThrows(
                org.springframework.security.access.AccessDeniedException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(102L, "r")));

        assertTrue(ex.getMessage().contains("target church scope"));
    }
}
