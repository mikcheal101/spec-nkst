package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** Guard checks deny unknown callers and unknown targets. */
@ExtendWith(MockitoExtension.class)
class CovPushSecurityUtilsRound4CGuardTest {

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

    private void authenticate(String name) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(name, null, List.of()));
    }

    private Member member(Long id, Long userId) {
        Member member = new Member();
        member.setId(id);
        member.setUserId(userId);
        return member;
    }

    @Test
    void subChurchTargetDeniesWithoutMember() {
        // Unknown callers manage no sub-church.
        authenticate("ghost");
        when(memberRepository.findByIdentifier("ghost")).thenReturn(Optional.empty());

        assertFalse(utils().canManageSubChurchTarget(9L));
    }

    @Test
    void subChurchTargetDeniesWithoutUserId() {
        // Rows without a user id manage no sub-church.
        authenticate("member");
        when(memberRepository.findByIdentifier("member"))
                .thenReturn(Optional.of(member(5L, null)));

        assertFalse(utils().canManageSubChurchTarget(9L));
    }

    @Test
    void subChurchTargetDeniesMissingTarget() {
        // Missing targets are not sub-churches.
        authenticate("member");
        when(memberRepository.findByIdentifier("member"))
                .thenReturn(Optional.of(member(5L, 42L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 9L)).thenReturn(false);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(any(), any())).thenReturn(List.of());
        when(churchRepository.findById(9L)).thenReturn(Optional.empty());

        assertFalse(utils().canManageSubChurchTarget(9L));
    }

    @Test
    void subChurchTargetDeniesTopLevelTarget() {
        // Top-level churches are not sub-church targets.
        authenticate("member");
        when(memberRepository.findByIdentifier("member"))
                .thenReturn(Optional.of(member(5L, 42L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 9L)).thenReturn(false);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(any(), any())).thenReturn(List.of());
        Church top = Church.builder().name("Top").address("A").build();
        top.setId(9L);
        when(churchRepository.findById(9L)).thenReturn(Optional.of(top));

        assertFalse(utils().canManageSubChurchTarget(9L));
    }

    @Test
    void parentCreateDeniesWithoutMember() {
        // Unknown callers create under no parent.
        authenticate("ghost");
        when(memberRepository.findByIdentifier("ghost")).thenReturn(Optional.empty());

        assertFalse(utils().canManageParentForCreate(9L));
    }

    @Test
    void parentCreateDeniesWithoutUserId() {
        // Rows without a user id create under no parent.
        authenticate("member");
        when(memberRepository.findByIdentifier("member"))
                .thenReturn(Optional.of(member(5L, null)));

        assertFalse(utils().canManageParentForCreate(9L));
    }

    @Test
    void assertParentCreateDeniesOutsideScope() {
        // Unscoped callers get a denial, not a silent false.
        authenticate("member");
        when(memberRepository.findByIdentifier("member"))
                .thenReturn(Optional.of(member(5L, 42L)));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 9L)).thenReturn(false);
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(any(), any())).thenReturn(List.of());

        assertThrows(AccessDeniedException.class,
                () -> utils().assertCanManageParentForCreate(9L));
    }
}
