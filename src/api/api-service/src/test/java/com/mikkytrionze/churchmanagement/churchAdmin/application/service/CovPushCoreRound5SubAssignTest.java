package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * T081 Round 5: reachable partials in {@link SubChurchAdminAssignmentServiceImpl}
 * (189 userId-null, 205 null-church/target-null, 210 null-parent-id exit, 217 missing ancestor).
 * Dead guards (178-179, 188 null-entity, 214-215 true-side, 248) are not forced; see report.
 */
@ExtendWith(MockitoExtension.class)
class CovPushCoreRound5SubAssignTest {

    @Mock private SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock private ChurchRepository churchRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private SubChurchAdminAssignmentAuditService assignmentAuditService;
    @Mock private ChurchAdminEventOutbox churchAdminEventOutbox;

    private SubChurchAdminAssignmentServiceImpl service;
    private Church parent;
    private Church child;

    @BeforeEach
    void setUp() {
        service = new SubChurchAdminAssignmentServiceImpl(assignmentRepository, churchRepository,
                memberRepository, securityUtils, assignmentAuditService, churchAdminEventOutbox);
        parent = Church.builder().id(1L).name("Parent").status("ACTIVE").build();
        child = Church.builder().id(2L).name("Child").status("ACTIVE").parentChurch(parent).build();
    }

    @Test
    void assign_rejectsAssigneeWithNullUserId() {
        Member noUser = Member.builder().id(10L).userId(null).church(child).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(noUser));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertEquals("Assignee must be an existing eligible user/member with a linked userId",
                ex.getMessage());
        verifyFailure("ASSIGN", "ASSIGNEE_INELIGIBLE");
        verifyNoInteractions(assignmentRepository, churchAdminEventOutbox);
    }

    @Test
    void assign_rejectsChurchlessAssignee() {
        Member churchless = Member.builder().id(10L).userId(100L).church(null).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(churchless));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertEquals("Assignee must belong to the target church hierarchy/subtree", ex.getMessage());
        verifyFailure("ASSIGN", "ASSIGNEE_INELIGIBLE");
        verifyNoInteractions(assignmentRepository, churchAdminEventOutbox);
    }

    @Test
    void assign_rejectsWhenTargetDisappearsMidCall() {
        Member assignee = Member.builder().id(10L).userId(100L).church(child).build();
        AtomicInteger calls = new AtomicInteger();
        when(churchRepository.findById(2L)).thenAnswer(inv -> {
            if (calls.getAndIncrement() == 0) {
                return Optional.of(child);
            }
            return Optional.empty();
        });
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertEquals("Assignee must belong to the target church hierarchy/subtree", ex.getMessage());
        verifyFailure("ASSIGN", "ASSIGNEE_INELIGIBLE");
        verifyNoInteractions(assignmentRepository, churchAdminEventOutbox);
    }

    @Test
    void assign_rejectsWhenIntermediateAncestorIsMissing() {
        Church ancestorParent = Church.builder().id(99L).name("P").status("ACTIVE").build();
        Church sideA = Church.builder().id(10L).name("A").status("ACTIVE")
                .parentChurch(ancestorParent).build();
        Member looped = Member.builder().id(12L).userId(102L).church(sideA).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(churchRepository.findById(10L)).thenReturn(Optional.of(sideA));
        when(churchRepository.findById(99L)).thenReturn(Optional.empty());
        when(memberRepository.findByUserId(102L)).thenReturn(Optional.of(looped));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(102L, "r")));

        assertEquals("Assignee must belong to the target church hierarchy/subtree", ex.getMessage());
        verifyFailure("ASSIGN", "ASSIGNEE_INELIGIBLE");
        verifyNoInteractions(assignmentRepository, churchAdminEventOutbox);
    }

    @Test
    void assign_rejectsWhenParentChainEndsInNullId() {
        Church orphanParent = Church.builder().name("Orphan").status("ACTIVE").build();
        Church sideA = Church.builder().id(10L).name("A").status("ACTIVE")
                .parentChurch(orphanParent).build();
        Member stray = Member.builder().id(12L).userId(102L).church(sideA).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(churchRepository.findById(10L)).thenReturn(Optional.of(sideA));
        when(memberRepository.findByUserId(102L)).thenReturn(Optional.of(stray));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(102L, "r")));

        assertEquals("Assignee must belong to the target church hierarchy/subtree", ex.getMessage());
        verifyFailure("ASSIGN", "ASSIGNEE_INELIGIBLE");
        verifyNoInteractions(assignmentRepository, churchAdminEventOutbox);
    }

    private void verifyFailure(String action, String reasonCode) {
        verify(assignmentAuditService, times(1)).recordFailure(argThat(a ->
                "FAILURE".equals(a.outcome()) && reasonCode.equals(a.reasonCode())
                        && action.equals(a.action())));
        verify(assignmentAuditService, times(1)).recordFailure(any());
        verify(assignmentAuditService, never()).recordSuccess(any());
    }
}
