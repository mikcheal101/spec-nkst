package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.support.ChurchHierarchyTestFixtures;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

@ExtendWith(MockitoExtension.class)
class SecurityUtilsTest {

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private ChurchRepository churchRepository;

    @Mock
    private UserChurchScopeRepository userChurchScopeRepository;

    @Mock
    private SubChurchAdminAssignmentRepository assignmentRepository;

    @InjectMocks
    private SecurityUtils securityUtils;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(String identifier) {
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(identifier, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private void authenticateSuperAdmin(String identifier) {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                identifier, null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private Member adminMember() {
        return ChurchHierarchyTestFixtures.member(7L, 42L, "admin@x.com");
    }

    private UserChurchScope scope(Church church) {
        return ChurchHierarchyTestFixtures.scope(42L, church);
    }

    private SubChurchAdminAssignment assignment(Church church, SubChurchAdminAssignment.Status status) {
        return SubChurchAdminAssignment.builder().assigneeUserId(42L).church(church).status(status).build();
    }

    @Test
    void shouldReturnChurchForLoggedInUser() {
        Church church = Church.builder().id(2L).name("Main Church").address("Address").build();
        Member member = Member.builder().id(1L).tel("user@x.com").church(church).build();
        authenticate("user@x.com");
        when(memberRepository.findByIdentifier("user@x.com")).thenReturn(Optional.of(member));
        when(churchRepository.findById(2L)).thenReturn(Optional.of(church));

        Church result = securityUtils.getLoggedInUserChurch();

        assertNotNull(result);
        assertEquals(2L, result.getId());
        assertEquals("Main Church", result.getName());
    }

    @Test
    void shouldThrowResourceNotFoundException_whenChurchIdNotFoundForUser() {
        authenticate("user@x.com");
        when(memberRepository.findByIdentifier("user@x.com")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> securityUtils.getLoggedInUserChurch());
    }

    @Test
    void shouldThrowResourceNotFoundException_whenChurchNotFound() {
        authenticate("user@x.com");
        Member member = Member.builder().id(1L).tel("user@x.com")
                .church(Church.builder().id(2L).name("C").address("A").build()).build();
        when(memberRepository.findByIdentifier("user@x.com")).thenReturn(Optional.of(member));
        when(churchRepository.findById(2L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> securityUtils.getLoggedInUserChurch());
    }

    @Test
    void shouldThrowResourceNotFoundException_whenNoAuthentication_forChurch() {
        assertThrows(ResourceNotFoundException.class, () -> securityUtils.getLoggedInUserChurch());
    }

    @Test
    void shouldReturnMemberForLoggedInUser() {
        Member member = Member.builder()
                .id(1L)
                .tel("user@x.com")
                .firstName("John")
                .lastName("Doe")
                .build();
        authenticate("user@x.com");
        when(memberRepository.findByIdentifier("user@x.com")).thenReturn(Optional.of(member));

        Member result = securityUtils.getLoggedInUser();

        assertNotNull(result);
        assertEquals(1L, result.getId());
    }

    @Test
    void identifierLookupsResolveOnlyTheCallerOwnRow() {
        // T120 (SC-004): the unscoped findByIdentifier read answers "who am I" from the
        // verified principal; the scoped findByUserId uid-fallback is not consulted when
        // the identifier already resolves, and no other church's row is reachable here.
        Member self = Member.builder()
                .id(5L)
                .tel("self@x.com")
                .firstName("Self")
                .lastName("User")
                .build();
        authenticate("self@x.com");
        when(memberRepository.findByIdentifier("self@x.com")).thenReturn(Optional.of(self));

        assertSame(self, securityUtils.getCurrentMemberOrNull());
        assertSame(self, securityUtils.getLoggedInUser());
        verify(memberRepository, never()).findByUserId(any());
    }

    @Test
    void shouldThrowResourceNotFoundException_whenMemberNotFoundForUser() {
        authenticate("user@x.com");
        when(memberRepository.findByIdentifier("user@x.com")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> securityUtils.getLoggedInUser());
    }

    @Test
    void shouldThrowResourceNotFoundException_whenNoAuthentication_forUser() {
        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> securityUtils.getLoggedInUser());

        assertEquals("Authentication context is missing", exception.getMessage());
    }

    @Test
    void dataAccessFailurePropagatesInsteadOfLookingLikeAnAbsentPrincipal() {
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken("member@x.com", null, List.of());
        auth.setDetails(java.util.Map.of("uid", 42L));
        SecurityContextHolder.getContext().setAuthentication(auth);
        var failure = new org.springframework.dao.DataAccessResourceFailureException("db down");
        when(memberRepository.findByUserId(42L)).thenThrow(failure);

        assertSame(failure, assertThrows(
                org.springframework.dao.DataAccessResourceFailureException.class,
                () -> securityUtils.getCurrentMemberOrNull()));
        assertSame(failure, assertThrows(
                org.springframework.dao.DataAccessResourceFailureException.class,
                () -> securityUtils.getLoggedInUser()));
        assertSame(failure, assertThrows(
                org.springframework.dao.DataAccessResourceFailureException.class,
                () -> securityUtils.getLoggedInUserChurch()));
    }

    @Test
    void hasChurchScope_includesDescendantsOfManagedParent() {
        Church parent = ChurchHierarchyTestFixtures.church(1L, "Parent", null);
        Church child = ChurchHierarchyTestFixtures.church(3L, "Child", parent);
        authenticate("admin@x.com");
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(adminMember()));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 3L)).thenReturn(false);
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope(parent)));
        when(churchRepository.findById(3L)).thenReturn(Optional.of(child));

        assertTrue(securityUtils.hasChurchScope(3L, true));
        assertFalse(securityUtils.hasChurchScope(3L, false));
    }

    @Test
    void isWithinAdministeredHierarchy_rejectsUnrelatedChurch() {
        Church managed = ChurchHierarchyTestFixtures.church(99L, "Managed", null);
        Church parent = ChurchHierarchyTestFixtures.church(1L, "Parent", null);
        Church child = ChurchHierarchyTestFixtures.church(3L, "Child", parent);
        authenticate("admin@x.com");
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope(managed)));
        when(churchRepository.findById(3L)).thenReturn(Optional.of(child));

        assertFalse(securityUtils.isWithinAdministeredHierarchy(42L, 3L));
    }

    @Test
    void canManageSubChurchTarget_rejectsParentChurchEvenWhenExplicitlyScoped() {
        Church parent = Church.builder().id(1L).name("Parent").address("p").build();
        authenticate("admin@x.com");
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(adminMember()));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 1L)).thenReturn(true);
        when(churchRepository.findById(1L)).thenReturn(Optional.of(parent));

        assertFalse(securityUtils.canManageSubChurchTarget(1L));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> securityUtils.assertCanManageSubChurchTarget(1L));
    }

    @Test
    void canManageSubChurchTarget_allowsDescendantInHierarchy() {
        Church parent = ChurchHierarchyTestFixtures.church(1L, "Parent", null);
        Church child = ChurchHierarchyTestFixtures.church(3L, "Child", parent);
        authenticate("admin@x.com");
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(adminMember()));
        when(userChurchScopeRepository.existsByUserIdAndChurchId(42L, 3L)).thenReturn(false);
        when(churchRepository.findById(3L)).thenReturn(Optional.of(child));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope(parent)));

        assertTrue(securityUtils.canManageSubChurchTarget(3L));
    }

    @Test
    void activeAssignment_grantsScopeForAssignedChurchAndDescendants_withoutUserChurchScope() {
        Church assigned = ChurchHierarchyTestFixtures.church(5L, "Assigned sub", ChurchHierarchyTestFixtures.church(1L, "Parent", null));
        Church descendant = ChurchHierarchyTestFixtures.church(6L, "Descendant", assigned);
        authenticate("admin@x.com");
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(adminMember()));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(42L, SubChurchAdminAssignment.Status.ACTIVE))
                .thenReturn(List.of(assignment(assigned, SubChurchAdminAssignment.Status.ACTIVE)));
        when(churchRepository.findById(6L)).thenReturn(Optional.of(descendant));
        when(churchRepository.findById(5L)).thenReturn(Optional.of(assigned));

        assertTrue(securityUtils.hasChurchScope(5L));
        assertTrue(securityUtils.hasChurchScope(6L, true));
        assertTrue(securityUtils.isWithinAdministeredHierarchy(42L, 6L));
        assertTrue(securityUtils.canManageSubChurchTarget(6L));
        assertTrue(securityUtils.canManageSubChurchTarget(5L));
    }

    @Test
    void removedAssignment_doesNotGrantScope() {
        Church assigned = ChurchHierarchyTestFixtures.church(5L, "Assigned sub", ChurchHierarchyTestFixtures.church(1L, "Parent", null));
        authenticate("admin@x.com");
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(adminMember()));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(42L, SubChurchAdminAssignment.Status.ACTIVE))
                .thenReturn(List.of(assignment(assigned, SubChurchAdminAssignment.Status.REMOVED)));

        assertFalse(securityUtils.hasChurchScope(5L, true));
        assertFalse(securityUtils.isWithinAdministeredHierarchy(42L, 5L));
    }

    @Test
    void activeAssignment_doesNotExtendOutsideAssignedHierarchy() {
        Church assigned = ChurchHierarchyTestFixtures.church(5L, "Assigned sub", ChurchHierarchyTestFixtures.church(1L, "Parent", null));
        Church outside = ChurchHierarchyTestFixtures.church(9L, "Outside", ChurchHierarchyTestFixtures.church(8L, "Outside parent", null));
        authenticate("admin@x.com");
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(adminMember()));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(42L, SubChurchAdminAssignment.Status.ACTIVE))
                .thenReturn(List.of(assignment(assigned, SubChurchAdminAssignment.Status.ACTIVE)));
        when(churchRepository.findById(9L)).thenReturn(Optional.of(outside));
        when(churchRepository.findById(8L)).thenReturn(Optional.of(outside.getParentChurch()));

        assertFalse(securityUtils.hasChurchScope(9L, true));
        assertFalse(securityUtils.canManageSubChurchTarget(9L));
    }

    @Test
    void managedParentExclusion_isPreservedForActiveAssignment() {
        Church parent = ChurchHierarchyTestFixtures.church(1L, "Parent", null);
        authenticate("admin@x.com");
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(adminMember()));
        when(assignmentRepository.findByAssigneeUserIdAndStatus(42L, SubChurchAdminAssignment.Status.ACTIVE))
                .thenReturn(List.of(assignment(parent, SubChurchAdminAssignment.Status.ACTIVE)));
        when(churchRepository.findById(1L)).thenReturn(Optional.of(parent));

        assertTrue(securityUtils.hasChurchScope(1L));
        assertFalse(securityUtils.canManageSubChurchTarget(1L));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> securityUtils.assertCanManageSubChurchTarget(1L));
    }

    @Test
    void superAdminBypassesHierarchyChecks() {
        authenticateSuperAdmin("root@x.com");

        assertTrue(securityUtils.isSuperAdmin());
        assertTrue(securityUtils.canManageParentForCreate(1L));
        assertTrue(securityUtils.canManageSubChurchTarget(3L));
        assertTrue(securityUtils.hasChurchScope(3L, true));
    }

    @Test
    void getScopedChurchIds_returnsExplicitScopeAndEveryDescendant() {
        Church parent = ChurchHierarchyTestFixtures.church(1L, "Parent", null);
        authenticate("admin@x.com");
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(adminMember()));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of(scope(parent)));
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(1L))).thenReturn(List.of(2L, 3L));
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(2L, 3L))).thenReturn(List.of(4L));
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(4L))).thenReturn(List.of());

        Set<Long> scopedIds = securityUtils.getScopedChurchIds();

        assertEquals(Set.of(1L, 2L, 3L, 4L), scopedIds);
        verify(churchRepository).findIdsByParentChurchIdIn(Set.of(1L));
        verify(churchRepository).findIdsByParentChurchIdIn(Set.of(2L, 3L));
        verify(churchRepository).findIdsByParentChurchIdIn(Set.of(4L));
    }

    @Test
    void readOnlyViewerWithoutExplicitScopeFallsBackToOwnMemberChurch() {
        Church home = Church.builder().id(5L).name("Home").build();
        Member self = Member.builder().id(1L).userId(42L).church(home).build();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "elder@x.com", null,
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("MEMBERS:VIEW"))));
        when(memberRepository.findByIdentifier("elder@x.com")).thenReturn(Optional.of(self));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(
                42L, SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(List.of());
        when(churchRepository.findIdsByParentChurchIdIn(Set.of(5L))).thenReturn(List.of(6L));

        assertEquals(Set.of(5L, 6L), securityUtils.getScopedChurchIds());
    }

    @Test
    void getCurrentUserIdOrNull_prefersVerifiedUidClaimOverTheMemberRow() {
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken("admin@x.com", null, List.of());
        auth.setDetails(java.util.Map.of("uid", 99L));
        SecurityContextHolder.getContext().setAuthentication(auth);

        assertEquals(99L, securityUtils.getCurrentUserIdOrNull());
        // A super admin has no member row; provenance must still resolve from the token alone.
        verifyNoInteractions(memberRepository);
    }

    @Test
    void getCurrentUserIdOrNull_fallsBackToTheLinkedMemberForLegacyTokens() {
        authenticate("admin@x.com");
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(adminMember()));

        assertEquals(42L, securityUtils.getCurrentUserIdOrNull());
    }

    @Test
    void churchAdministratorWithoutAssignmentStillSeesNothing() {
        Church home = Church.builder().id(5L).name("Home").build();
        Member self = Member.builder().id(1L).userId(42L).church(home).build();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin@x.com", null,
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CHURCH_ADMIN"))));
        when(memberRepository.findByIdentifier("admin@x.com")).thenReturn(Optional.of(self));
        when(userChurchScopeRepository.findByUserId(42L)).thenReturn(List.of());
        when(assignmentRepository.findByAssigneeUserIdAndStatus(
                42L, SubChurchAdminAssignment.Status.ACTIVE)).thenReturn(List.of());

        assertTrue(securityUtils.getScopedChurchIds().isEmpty());
        verifyNoInteractions(churchRepository);
    }
}
