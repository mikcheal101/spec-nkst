package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService;
import com.mikkytrionze.churchmanagement.shared.audit.SecurityDenialAuditService;
import com.mikkytrionze.churchmanagement.shared.exception.SelfRoleChangeNotAllowedException;
import com.mikkytrionze.churchmanagement.shared.exception.SelfTargetNotAllowedException;
import com.mikkytrionze.churchmanagement.shared.role.RoleHolderSupport;

/**
 * T081 round-5: reachable misses in {@link SelfTargetGuard}, the self-target
 * exceptions, and {@link RoleHolderSupport}.
 *
 * <p>Every deny path pins the exact audit row (action, resource type,
 * resource id, code) alongside the thrown contract exception; every pass path
 * pins silence via {@code verifyNoInteractions} on the denial audit service.
 */
class CovPushSharedRound5GuardTest {

    private SecurityUtils securityUtils;
    private SecurityDenialAuditService denialAuditService;
    private SelfTargetGuard guard;

    @BeforeEach
    void setUp() {
        securityUtils = mock(SecurityUtils.class);
        denialAuditService = mock(SecurityDenialAuditService.class);
        guard = new SelfTargetGuard(securityUtils, denialAuditService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void unresolvedMemberActorDenies() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        SelfTargetNotAllowedException thrown = assertThrows(SelfTargetNotAllowedException.class,
                () -> guard.assertNotSelfMember(null));

        assertEquals(SelfTargetNotAllowedException.CODE, thrown.getCode());
        verify(denialAuditService).recordDenied(eq(SelfTargetGuard.ACTION_SELF_TARGET), eq("MEMBER"),
                isNull(), eq(SelfTargetNotAllowedException.CODE));
    }

    @Test
    void selfMemberIdDeniesWhileOtherPasses() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(5L).build());

        assertThrows(SelfTargetNotAllowedException.class, () -> guard.assertNotSelfMember(5L));
        assertDoesNotThrow(() -> guard.assertNotSelfMember(9L));
        verify(denialAuditService, times(1)).recordDenied(eq(SelfTargetGuard.ACTION_SELF_TARGET),
                eq("MEMBER"), eq("5"), eq(SelfTargetNotAllowedException.CODE));
    }

    @Test
    void unresolvedUserActorDeniesNullTarget() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(null);

        assertThrows(SelfTargetNotAllowedException.class, () -> guard.assertNotSelfMemberUser(null));
        verify(denialAuditService).recordDenied(eq(SelfTargetGuard.ACTION_SELF_TARGET), eq("USER"),
                isNull(), eq(SelfTargetNotAllowedException.CODE));
    }

    @Test
    void selfUserIdDeniesWhileNullTargetPasses() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(7L);

        assertThrows(SelfTargetNotAllowedException.class, () -> guard.assertNotSelfMemberUser(7L));
        assertDoesNotThrow(() -> guard.assertNotSelfMemberUser(null));
        verify(denialAuditService, times(1)).recordDenied(eq(SelfTargetGuard.ACTION_SELF_TARGET),
                eq("USER"), eq("7"), eq(SelfTargetNotAllowedException.CODE));
    }

    @Test
    void unresolvedRoleActorDenies() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(null);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);

        assertThrows(SelfRoleChangeNotAllowedException.class,
                () -> guard.assertNotSelfRoleChange(null, null, "deacon"));
        verify(denialAuditService).recordDenied(eq(SelfTargetGuard.ACTION_SELF_ROLE), eq("USER"),
                isNull(), eq(SelfRoleChangeNotAllowedException.CODE));
    }

    @Test
    void selfUserAndMemberRoleChangesDeny() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(7L);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(5L).build());

        assertThrows(SelfRoleChangeNotAllowedException.class,
                () -> guard.assertNotSelfRoleChange(7L, 9L, "DEACON"));
        assertThrows(SelfRoleChangeNotAllowedException.class,
                () -> guard.assertNotSelfRoleChange(8L, 5L, " ELDER "));
        verify(denialAuditService, times(1)).recordDenied(eq(SelfTargetGuard.ACTION_SELF_ROLE),
                eq("USER"), eq("7"), eq(SelfRoleChangeNotAllowedException.CODE));
        verify(denialAuditService, times(1)).recordDenied(eq(SelfTargetGuard.ACTION_SELF_ROLE),
                eq("USER"), eq("5"), eq(SelfRoleChangeNotAllowedException.CODE));
    }

    @Test
    void accountlessAndForeignRoleChangesPass() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getCurrentUserIdOrNull()).thenReturn(7L);
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(Member.builder().id(5L).build());

        assertDoesNotThrow(() -> guard.assertNotSelfRoleChange(null, null, "deacon"));
        assertDoesNotThrow(() -> guard.assertNotSelfRoleChange(8L, 9L, "USHER"));
        assertDoesNotThrow(() -> guard.assertNotSelfRoleChange(8L, 9L, null));
        verifyNoInteractions(denialAuditService);
    }

    @Test
    void selfRoleMessagesPinFallbacks() {
        assertTrue(new SelfRoleChangeNotAllowedException(null).getMessage().contains("this operation"));
        assertTrue(new SelfRoleChangeNotAllowedException("   ").getMessage().contains("this operation"));
        assertTrue(new SelfRoleChangeNotAllowedException("ELDER").getMessage().contains("ELDER"));
        assertEquals(SelfRoleChangeNotAllowedException.CODE,
                new SelfRoleChangeNotAllowedException("ELDER").getCode());
    }

    @Test
    void selfTargetMessagesPinFallbacks() {
        assertTrue(new SelfTargetNotAllowedException(null).getMessage().contains("this action"));
        assertTrue(new SelfTargetNotAllowedException("   ").getMessage().contains("this action"));
        assertTrue(new SelfTargetNotAllowedException("ban").getMessage().contains("ban"));
        assertEquals(SelfTargetNotAllowedException.CODE,
                new SelfTargetNotAllowedException("ban").getCode());
    }

    @Test
    void actorNameAndEnqueueHandleNulls() {
        SecurityContextHolder.clearContext();
        assertEquals("unknown", RoleHolderSupport.currentActorName());

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("operator", null, List.of()));
        assertEquals("operator", RoleHolderSupport.currentActorName());

        SearchOutboxService outbox = mock(SearchOutboxService.class);
        RoleHolderSupport.enqueueMember(Member.builder().id(1L).build(), null);
        RoleHolderSupport.enqueueMember(null, outbox);
        verifyNoInteractions(outbox);
    }
}
