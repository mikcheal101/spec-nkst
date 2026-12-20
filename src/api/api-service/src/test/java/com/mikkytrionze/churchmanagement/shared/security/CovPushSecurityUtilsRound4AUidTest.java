package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** UID-claim reads use the verified token first. */
@ExtendWith(MockitoExtension.class)
class CovPushSecurityUtilsRound4AUidTest {

    @Mock private MemberRepository memberRepository;
    @Mock private ChurchRepository churchRepository;
    @Mock private UserChurchScopeRepository userChurchScopeRepository;
    @Mock private SubChurchAdminAssignmentRepository assignmentRepository;

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private SecurityUtils utils() {
        return new SecurityUtils(memberRepository, churchRepository,
                userChurchScopeRepository, assignmentRepository);
    }

    private void authenticate(String name, Map<String, Object> details) {
        var auth = new UsernamePasswordAuthenticationToken(name, null, List.of());
        auth.setDetails(details);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private Member member(Long id, Long userId) {
        Member member = new Member();
        member.setId(id);
        member.setUserId(userId);
        return member;
    }

    @Test
    void stringUidFallsBackToNullMember() {
        // Non-numeric uid claim carries no identity and must never reach the identifier.
        authenticate("u1", Map.of("uid", "abc"));

        assertNull(utils().getCurrentMemberOrNull());
        verify(memberRepository, never()).findByIdentifier(any());
    }

    @Test
    void numericUidResolvesLinkedMember() {
        // Numeric uid claim answers identity via user id, ahead of the identifier.
        authenticate("u1", Map.of("uid", 42L));
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.of(member(5L, 42L)));

        assertEquals(42L, utils().getCurrentMemberOrNull().getUserId());
    }

    @Test
    void numericUidWinsOverAMatchingIdentifier() {
        // A stale identifier match must never shadow the immutable uid claim.
        authenticate("old-tel", Map.of("uid", 42L));
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.of(member(5L, 42L)));

        assertEquals(5L, utils().getCurrentMemberOrNull().getId());
        verify(memberRepository, never()).findByIdentifier(any());
    }

    @Test
    void uidWithoutMemberRowNeverFallsBackToIdentifier() {
        // A uid-bearing token whose account has no member row fails closed: the
        // unlinked-row string match is gone, reconciliation links it explicitly.
        authenticate("new-tel", Map.of("uid", 42L));
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.empty());

        assertNull(utils().getCurrentMemberOrNull());
        verify(memberRepository, never()).findByIdentifier(any());
    }

    @Test
    void numericUidWithoutRowResolvesToNull() {
        // Unknown uid claims stay fail-closed.
        authenticate("u1", Map.of("uid", 42L));
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.empty());

        assertNull(utils().getCurrentMemberOrNull());
        verify(memberRepository, never()).findByIdentifier(any());
    }

    @Test
    void numericStringUidResolvesToUserId() {
        // String-encoded uid claims parse to the same identity as a Number.
        authenticate("u1", Map.of("uid", "42"));
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.of(member(5L, 42L)));

        assertEquals(42L, utils().getCurrentUidOrNull());
        assertEquals(5L, utils().getCurrentMemberOrNull().getId());
        verify(memberRepository, never()).findByIdentifier(any());
    }

    @Test
    void stringUidDeniesLoggedInUser() {
        // Non-numeric uid claims cannot identify a row and never fall back.
        authenticate("ghost", Map.of("uid", "abc"));

        assertThrows(ResourceNotFoundException.class, () -> utils().getLoggedInUser());
        verify(memberRepository, never()).findByIdentifier(any());
    }

    @Test
    void numericUidResolvesLoggedInUser() {
        // Numeric uid claims identify the row by user id, ahead of the identifier.
        authenticate("ghost", Map.of("uid", 42L));
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.of(member(5L, 42L)));

        assertEquals(42L, utils().getLoggedInUser().getUserId());
    }

    @Test
    void numericUidWithoutRowDeniesLoggedInUser() {
        // Unknown uid claims disclose no row.
        authenticate("ghost", Map.of("uid", 42L));
        when(memberRepository.findByUserId(42L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> utils().getLoggedInUser());
        verify(memberRepository, never()).findByIdentifier(any());
    }
}
