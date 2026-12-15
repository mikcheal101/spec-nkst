package com.mikkytrionze.churchmanagement.churchAdmin.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

/**
 * T074 (F6): covers the defensive private branches in {@link SubChurchAdminAssignmentServiceImpl}
 * that no public API path can reach. Each public entry point validates or resolves before these
 * guards, so the true sides below are only exercisable via direct invocation.
 *
 * <ul>
 *   <li>resolveAssignee line 180: null assigneeUserId (validateRequest rejects it first).</li>
 *   <li>ensureEligibleAssignee lines 190-191: null assignee (resolveAssignee throws first).</li>
 *   <li>assertAssigneeInCallerScope line 217: null assignee church (ensureEligible rejects first).</li>
 *   <li>publishRoleEvent line 269: null assigneeUserId (eligibility enforced before publish).</li>
 * </ul>
 *
 * <p>isWithinTargetSubtree line 235 ({@code ? target} side) is intentionally not covered: line 232
 * returns true on the identical condition, so the true side is unreachable dead code. Production
 * code is left untouched.
 */
@ExtendWith(MockitoExtension.class)
class CovPushRound7DefensiveBranchTest {

    @Mock private SubChurchAdminAssignmentRepository assignmentRepository;
    @Mock private ChurchRepository churchRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private SubChurchAdminAssignmentAuditService assignmentAuditService;
    @Mock private ChurchAdminEventOutbox churchAdminEventOutbox;

    private SubChurchAdminAssignmentServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SubChurchAdminAssignmentServiceImpl(assignmentRepository, churchRepository,
                memberRepository, securityUtils, assignmentAuditService, churchAdminEventOutbox);
        lenient().when(securityUtils.getCurrentUserIdOrNull()).thenReturn(1L);
    }

    @Test
    void resolveAssignee_rejectsNullUserId() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> invoke("resolveAssignee",
                        new Class<?>[] {Long.class, Long.class, String.class}, 2L, null, "ASSIGN"));

        assertEquals("assigneeUserId is required", ex.getMessage());
        verifyFailure("ASSIGN", "VALIDATION_FAILED");
    }

    @Test
    void ensureEligibleAssignee_rejectsNullAssignee() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> invoke("ensureEligibleAssignee",
                        new Class<?>[] {Long.class, Member.class, Long.class, String.class},
                        2L, null, null, "ASSIGN"));

        assertEquals("Assignee must be an existing eligible user/member with a linked userId",
                ex.getMessage());
        verifyFailure("ASSIGN", "ASSIGNEE_INELIGIBLE");
    }

    @Test
    void assertAssigneeInCallerScope_allowsChurchlessAssigneeInsideCallerScope() {
        Member churchless = Member.builder().id(10L).userId(100L).church(null).build();
        lenient().when(securityUtils.hasChurchScope(isNull(), eq(true))).thenReturn(true);

        assertDoesNotThrow(() -> invoke("assertAssigneeInCallerScope",
                new Class<?>[] {Long.class, Member.class, Long.class, String.class},
                2L, churchless, null, "ASSIGN"));

        verify(assignmentAuditService, never()).recordFailure(any());
    }

    @Test
    void assertAssigneeInCallerScope_rejectsChurchlessAssigneeOutsideCallerScope() {
        Member churchless = Member.builder().id(10L).userId(100L).church(null).build();

        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> invoke("assertAssigneeInCallerScope",
                        new Class<?>[] {Long.class, Member.class, Long.class, String.class},
                        2L, churchless, null, "ASSIGN"));

        assertEquals("Assignee is outside the caller scope", ex.getMessage());
        verifyFailure("ASSIGN", "AUTHZ_FORBIDDEN");
    }

    @Test
    void publishRoleEvent_ignoresNullAssigneeUserId() {
        assertDoesNotThrow(() -> invoke("publishRoleEvent",
                new Class<?>[] {boolean.class, Long.class, Long.class}, false, 2L, null));

        verifyNoInteractions(churchAdminEventOutbox);
    }

    private void verifyFailure(String action, String reasonCode) {
        verify(assignmentAuditService, times(1)).recordFailure(argThat(a ->
                "FAILURE".equals(a.outcome()) && reasonCode.equals(a.reasonCode())
                        && action.equals(a.action())));
        verify(assignmentAuditService, times(1)).recordFailure(any());
        verify(assignmentAuditService, never()).recordSuccess(any());
    }

    private Object invoke(String name, Class<?>[] types, Object... args) {
        try {
            Method method = SubChurchAdminAssignmentServiceImpl.class.getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method.invoke(service, args);
        } catch (InvocationTargetException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException(cause);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
