package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/** Scope reads stay empty without an assigned church. */
@ExtendWith(MockitoExtension.class)
class CovPushSecurityUtilsRound4BScopeTest {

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

    private void authenticate(String name, String... authorities) {
        var grants = java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(name, null, grants));
    }

    private Member member(Long id, Long userId, Church church) {
        Member member = new Member();
        member.setId(id);
        member.setUserId(userId);
        member.setChurch(church);
        return member;
    }

    private Church church(Long id) {
        Church church = Church.builder().name("C").address("A").build();
        church.setId(id);
        return church;
    }

    @Test
    void viewerWithoutMemberRowSeesNothing() {
        // No caller row means no fallback church.
        authenticate("viewer", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer")).thenReturn(Optional.empty());

        assertTrue(utils().getScopedChurchIds().isEmpty());
    }

    @Test
    void viewerWithoutMemberChurchSeesNothing() {
        // A church-less row contributes no fallback church.
        authenticate("viewer", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer"))
                .thenReturn(Optional.of(member(5L, 42L, null)));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any())).thenReturn(List.of());

        assertTrue(utils().getScopedChurchIds().isEmpty());
    }

    @Test
    void viewerWithoutChurchIdSeesNothing() {
        // A church without an id contributes no fallback church.
        authenticate("viewer", "MEMBERS:VIEW");
        when(memberRepository.findByIdentifier("viewer"))
                .thenReturn(Optional.of(member(5L, 42L, church(null))));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any())).thenReturn(List.of());

        assertTrue(utils().getScopedChurchIds().isEmpty());
    }

    @Test
    void hierarchyWalkStopsOnParentCycle() {
        // A parent loop denies instead of looping forever.
        Church a = church(10L);
        Church b = church(11L);
        a.setParentChurch(b);
        b.setParentChurch(a);
        Church managed = church(99L);
        when(userChurchScopeRepository.findByUserId(42L))
                .thenReturn(List.of(UserChurchScope.builder().userId(42L).church(managed).build()));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any())).thenReturn(List.of());
        when(churchRepository.findById(10L)).thenReturn(Optional.of(a));
        when(churchRepository.findById(11L)).thenReturn(Optional.of(b));

        assertFalse(utils().isWithinAdministeredHierarchy(42L, 10L));
    }

    @Test
    void legacyChurchAdminWithoutAssignmentSeesNothing() {
        // The legacy admin grant behaves like the role grant.
        authenticate("admin", "CHURCH_ADMIN");
        when(memberRepository.findByIdentifier("admin"))
                .thenReturn(Optional.of(member(5L, 42L, church(7L))));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(eq(42L), any())).thenReturn(List.of());

        assertTrue(utils().getScopedChurchIds().isEmpty());
    }

    @Test
    void assignmentWithoutChurchGrantsNothing() {
        // A church-less assignment row carries no scope.
        authenticate("member");
        when(memberRepository.findByIdentifier("member"))
                .thenReturn(Optional.of(member(5L, 42L, church(7L))));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 5L)).thenReturn(false);
        when(assignmentRepository.findByAssigneeUserIdAndStatus(
                eq(42L), eq(SubChurchAdminAssignment.Status.ACTIVE)))
                .thenReturn(List.of(SubChurchAdminAssignment.builder()
                        .assigneeUserId(42L)
                        .church(null)
                        .status(SubChurchAdminAssignment.Status.ACTIVE)
                        .build()));

        assertFalse(utils().hasChurchScope(5L));
    }
}
