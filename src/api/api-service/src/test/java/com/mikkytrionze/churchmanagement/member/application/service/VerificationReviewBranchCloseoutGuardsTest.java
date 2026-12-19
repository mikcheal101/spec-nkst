package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Branch-closeout for the verification scope guards: fail-closed, exact
 * authority sets, zero identifiers on deny. Covers MemberVerificationGuards
 * and MemberVerificationReviewGuards toward the 95% branch gate.
 */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutGuardsTest {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberVerificationStatusRepository statusRepository;
    @Mock private SecurityUtils securityUtils;

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    private MemberVerificationGuards guards() {
        return new MemberVerificationGuards(memberRepository, statusRepository, securityUtils);
    }

    private MemberVerificationReviewGuards reviewGuards() {
        return new MemberVerificationReviewGuards(memberRepository, statusRepository, securityUtils);
    }

    private static void auth(String... roles) {
        var authorities = Arrays.stream(roles).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("principal", null, authorities));
    }

    private static Member churchMember(Long id, Long churchId) {
        Member member = new Member();
        member.setId(id);
        if (churchId != null) {
            Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
            church.setId(churchId);
            member.setChurch(church);
        }
        return member;
    }

    private static MemberVerificationStatus versionRow(Long memberId, String status, int version) {
        return MemberVerificationStatus.builder().memberId(memberId).status(status)
                .effectiveAt(LocalDateTime.now().withSecond(0).withNano(0)).version(version).build();
    }

    @Test
    void identifiersAndKnownStatus() {
        var both = assertThrows(MemberVerificationExceptions.VerificationValidationException.class,
                () -> guards().requireIdentifiers(null, null));
        assertTrue(both.getFields().containsKey("memberId") && both.getFields().containsKey("churchId"));
        assertEquals("memberId is required", assertThrows(
                MemberVerificationExceptions.VerificationValidationException.class,
                () -> guards().requireIdentifiers(null, 1L)).getFields().get("memberId"));
        assertEquals("churchId is required", assertThrows(
                MemberVerificationExceptions.VerificationValidationException.class,
                () -> guards().requireIdentifiers(7L, null)).getFields().get("churchId"));
        assertDoesNotThrow(() -> guards().requireIdentifiers(7L, 1L));
        assertTrue(MemberVerificationGuards.isKnownStatus(MemberVerificationStatus.VERIFIED));
        assertTrue(MemberVerificationGuards.isKnownStatus(MemberVerificationStatus.PENDING_VERIFICATION));
        assertTrue(MemberVerificationGuards.isKnownStatus(MemberVerificationStatus.REJECTED));
        assertTrue(MemberVerificationGuards.isKnownStatus(MemberVerificationStatus.ONBOARDING_INCOMPLETE));
        assertFalse(MemberVerificationGuards.isKnownStatus("weird"));
        assertFalse(MemberVerificationGuards.isKnownStatus(null));
    }

    @Test
    void adminAuthorityExactSet() {
        assertThrows(MemberProfileService.UnauthenticatedException.class, () -> guards().requireAdmin());
        auth("ROLE_ANONYMOUS");
        assertThrows(MemberProfileService.UnauthenticatedException.class, () -> guards().requireAdmin());
        GrantedAuthority nil = mock(GrantedAuthority.class);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("principal", null, List.of(nil)));
        assertThrows(MemberVerificationExceptions.VerificationAdminOnlyException.class,
                () -> guards().requireAdmin());
        for (String role : List.of("ROLE_ADMIN", "ROLE_PASTOR", "ROLE_CHURCH_ADMIN", "ADMIN",
                "PASTOR", "CHURCH_ADMIN", "role_admin")) {
            auth(role);
            assertDoesNotThrow(() -> guards().requireAdmin(), "admin role rejected: " + role);
        }
        for (String role : List.of("ROLE_CLERK", "ROLE_MEMBER", "ROLE_USER", "CLERK")) {
            auth(role);
            assertThrows(MemberVerificationExceptions.VerificationAdminOnlyException.class,
                    () -> guards().requireAdmin(), "non-admin role allowed: " + role);
        }
        SecurityContextHolder.clearContext();
    }

    @Test
    void memberAndCallerScope() {
        when(memberRepository.findById(7L)).thenReturn(Optional.empty());
        assertThrows(MemberVerificationExceptions.VerificationSubjectNotFoundException.class,
                () -> guards().requireMember(7L));
        var cross = assertThrows(MemberVerificationExceptions.VerificationCrossChurchException.class,
                () -> guards().requireSameChurch(churchMember(7L, 2L), 1L));
        assertFalse(cross.getMessage().matches("(?s).*\\d.*"), "deny must carry no identifiers");
        assertThrows(MemberVerificationExceptions.VerificationCrossChurchException.class,
                () -> guards().requireSameChurch(churchMember(7L, null), 1L));
        assertDoesNotThrow(() -> guards().requireSameChurch(churchMember(7L, 1L), 1L));
        assertDoesNotThrow(() -> guards().requireCallerScope(1L));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(9L, 1L));
        when(securityUtils.hasChurchScope(1L, true)).thenReturn(false, true);
        assertThrows(MemberVerificationExceptions.VerificationCrossChurchException.class,
                () -> guards().requireCallerScope(1L));
        assertDoesNotThrow(() -> guards().requireCallerScope(1L));
    }

    @Test
    void reviewAuthorityExactSet() {
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> reviewGuards().requireReviewAuthority());
        auth("ROLE_ANONYMOUS");
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> reviewGuards().requireReviewAuthority());
        for (String role : List.of("ROLE_ADMIN", "ROLE_PASTOR", "ROLE_CHURCH_ADMIN", "ADMIN",
                "PASTOR", "CHURCH_ADMIN", "ROLE_CLERK", "role_clerk")) {
            auth(role);
            assertDoesNotThrow(() -> reviewGuards().requireReviewAuthority(), "denied: " + role);
        }
        for (String role : List.of("ROLE_MEMBER", "ROLE_USER", "ROLE_GUEST", "ROLE_VIEWER",
                "ROLE_CLERKS", "CLERK")) {
            auth(role);
            assertThrows(MemberVerificationExceptions.VerificationAdminOnlyException.class,
                    () -> reviewGuards().requireReviewAuthority(), "allowed: " + role);
        }
        SecurityContextHolder.clearContext();
    }

    @Test
    void revokeAuthorityAndSelfReview() {
        auth("ROLE_CLERK");
        assertThrows(MemberVerificationExceptions.VerificationAdminOnlyException.class,
                () -> reviewGuards().requireRevokeAuthority());
        auth("ROLE_MEMBER");
        assertThrows(MemberVerificationExceptions.VerificationAdminOnlyException.class,
                () -> reviewGuards().requireRevokeAuthority());
        auth("ROLE_ADMIN");
        assertDoesNotThrow(() -> reviewGuards().requireRevokeAuthority());
        auth("ROLE_PASTOR");
        assertDoesNotThrow(() -> reviewGuards().requireRevokeAuthority());
        SecurityContextHolder.clearContext();
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> reviewGuards().requireRevokeAuthority());
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(7L, 1L));
        assertThrows(MemberVerificationExceptions.VerificationSelfApprovalException.class,
                () -> reviewGuards().requireNotSelfReview(churchMember(7L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(9L, 1L));
        assertDoesNotThrow(() -> reviewGuards().requireNotSelfReview(churchMember(7L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        assertDoesNotThrow(() -> reviewGuards().requireNotSelfReview(churchMember(7L, 1L)));
    }

    @Test
    void reviewKeyVersionPendingGates() {
        for (String bad : new String[] {null, "   "}) {
            assertTrue(assertThrows(MemberVerificationExceptions.VerificationBadRequestException.class,
                    () -> reviewGuards().requireReviewKey(bad)).getFields().containsKey("idempotencyKey"));
        }
        assertEquals("k-1", reviewGuards().requireReviewKey("k-1"));
        for (Integer bad : new Integer[] {null, 0, -2}) {
            assertTrue(assertThrows(MemberVerificationExceptions.VerificationBadRequestException.class,
                    () -> reviewGuards().requireReviewVersion(bad)).getFields().containsKey("version"));
        }
        assertEquals(2, reviewGuards().requireReviewVersion(2));
        assertThrows(MemberVerificationExceptions.VerificationTransitionException.class, () ->
                reviewGuards().requirePendingForDecision(MemberVerificationStatus.VERIFIED,
                        MemberVerificationStatus.VERIFIED));
        assertDoesNotThrow(() -> reviewGuards().requirePendingForDecision(
                MemberVerificationStatus.PENDING_VERIFICATION, MemberVerificationStatus.VERIFIED));
        assertDoesNotThrow(() -> reviewGuards().requireResubmittable(MemberVerificationStatus.REJECTED));
        assertDoesNotThrow(() -> reviewGuards().requireResubmittable(
                MemberVerificationStatus.PENDING_VERIFICATION));
        assertThrows(MemberVerificationExceptions.VerificationGatedException.class, () ->
                reviewGuards().requireResubmittable(MemberVerificationStatus.VERIFIED));
        assertThrows(MemberVerificationExceptions.VerificationGatedException.class, () ->
                reviewGuards().requireResubmittable(MemberVerificationStatus.ONBOARDING_INCOMPLETE));
    }

    @Test
    void resubmitScopeSelfVsNonOwner() {
        when(memberRepository.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(7L, 1L));
        assertDoesNotThrow(() -> reviewGuards().requireResubmitScope(7L, 1L));
        verify(securityUtils, never()).hasChurchScope(any(), anyBoolean());
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(9L, 1L));
        when(securityUtils.hasChurchScope(1L, true)).thenReturn(true);
        var denied = assertThrows(MemberVerificationExceptions.VerificationCrossChurchException.class,
                () -> reviewGuards().requireResubmitScope(7L, 1L));
        assertFalse(denied.getMessage().matches("(?s).*\\d.*"), "deny must carry no identifiers");
    }

    @Test
    void revokeReasonAndVerifiedGate() {
        assertThrows(MemberVerificationExceptions.VerificationValidationException.class,
                () -> reviewGuards().requireRevokeReason(null));
        assertThrows(MemberVerificationExceptions.VerificationValidationException.class,
                () -> reviewGuards().requireRevokeReason("  too short "));
        assertThrows(MemberVerificationExceptions.VerificationValidationException.class,
                () -> reviewGuards().requireRevokeReason("x".repeat(501)));
        assertEquals("a valid revocation reason here",
                reviewGuards().requireRevokeReason("  a valid revocation reason here  "));
        assertThrows(MemberVerificationExceptions.VerificationTransitionException.class, () ->
                reviewGuards().requireVerifiedForRevoke(7L, MemberVerificationStatus.REJECTED, 1));
        when(statusRepository.findById(7L))
                .thenReturn(Optional.of(versionRow(7L, MemberVerificationStatus.VERIFIED, 4)));
        assertThrows(MemberVerificationExceptions.VerificationConflictException.class, () ->
                reviewGuards().requireVerifiedForRevoke(7L, MemberVerificationStatus.VERIFIED, 3));
        assertDoesNotThrow(() ->
                reviewGuards().requireVerifiedForRevoke(7L, MemberVerificationStatus.VERIFIED, 4));
        when(statusRepository.findById(7L)).thenReturn(Optional.empty());
        assertDoesNotThrow(() ->
                reviewGuards().requireVerifiedForRevoke(7L, MemberVerificationStatus.VERIFIED, 4));
    }

    @Test
    void reviewAndRevokeScopeEndToEnd() {
        auth("ROLE_ADMIN");
        when(memberRepository.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(9L, 1L));
        when(securityUtils.hasChurchScope(1L, true)).thenReturn(true);
        assertDoesNotThrow(() -> reviewGuards().requireReviewScope(7L, 1L));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(7L, 1L));
        assertThrows(MemberVerificationExceptions.VerificationSelfApprovalException.class,
                () -> reviewGuards().requireReviewScope(7L, 1L));
        when(memberRepository.findById(7L)).thenReturn(Optional.of(churchMember(7L, 2L)));
        var cross = assertThrows(MemberVerificationExceptions.VerificationCrossChurchException.class,
                () -> reviewGuards().requireReviewScope(7L, 1L));
        assertFalse(cross.getMessage().matches("(?s).*\\d.*"), "deny must carry no identifiers");
        auth("ROLE_PASTOR");
        when(memberRepository.findById(7L)).thenReturn(Optional.of(churchMember(7L, 1L)));
        when(securityUtils.getCurrentMemberOrNull()).thenReturn(churchMember(9L, 1L));
        assertDoesNotThrow(() -> reviewGuards().requireRevokeScope(7L, 1L));
    }

}
