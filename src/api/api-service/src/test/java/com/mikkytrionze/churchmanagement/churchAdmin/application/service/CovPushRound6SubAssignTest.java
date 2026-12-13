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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

/**
 * T081 Round 6: pins the two reachable {@code isWithinTargetSubtree} null-id
 * sides at line 205 — a target church with a null id on re-read, and an
 * assignee church with a null id.
 */
@ExtendWith(MockitoExtension.class)
class CovPushRound6SubAssignTest {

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
    void assign_rejectsWhenTargetReReadHasNullId() {
        Church idLessTarget = Church.builder().name("Ghost").status("ACTIVE").build();
        assertNull(idLessTarget.getId());
        Member assignee = Member.builder().id(10L).userId(100L).church(child).build();
        when(churchRepository.findById(2L))
                .thenReturn(Optional.of(child), Optional.of(idLessTarget));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(assignee));

        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertEquals("Assignee is outside the target church scope", ex.getMessage());
        verifyFailure("ASSIGN", "AUTHZ_FORBIDDEN");
        verifyNoInteractions(assignmentRepository, churchAdminEventOutbox);
    }

    @Test
    void assign_rejectsWhenAssigneeChurchHasNullId() {
        Church noIdChurch = Church.builder().name("NoId").status("ACTIVE").build();
        assertNull(noIdChurch.getId());
        Member stray = Member.builder().id(10L).userId(100L).church(noIdChurch).build();
        when(churchRepository.findById(2L)).thenReturn(Optional.of(child));
        when(memberRepository.findByUserId(100L)).thenReturn(Optional.of(stray));

        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> service.assign(2L, new SubChurchAdminAssignmentRequest(100L, "r")));

        assertEquals("Assignee is outside the target church scope", ex.getMessage());
        verifyFailure("ASSIGN", "AUTHZ_FORBIDDEN");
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
