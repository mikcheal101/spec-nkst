package com.mikkytrionze.churchmanagement.shared.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.support.ChurchHierarchyTestFixtures;
import java.util.List;
import java.util.Optional;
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

    @Test
    void shouldReturnChurchForLoggedInUser() {
        Church church = Church.builder().id(2L).name("Main Church").address("Address").build();
        authenticate("user@x.com");
        when(memberRepository.findChurchIdByIdentifier("user@x.com")).thenReturn(Optional.of(2L));
        when(churchRepository.findById(2L)).thenReturn(Optional.of(church));

        Church result = securityUtils.getLoggedInUserChurch();

        assertNotNull(result);
        assertEquals(2L, result.getId());
        assertEquals("Main Church", result.getName());
    }

    @Test
    void shouldThrowResourceNotFoundException_whenChurchIdNotFoundForUser() {
        authenticate("user@x.com");
        when(memberRepository.findChurchIdByIdentifier("user@x.com")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> securityUtils.getLoggedInUserChurch());
    }

    @Test
    void shouldThrowResourceNotFoundException_whenChurchNotFound() {
        authenticate("user@x.com");
        when(memberRepository.findChurchIdByIdentifier("user@x.com")).thenReturn(Optional.of(2L));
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
    void superAdminBypassesHierarchyChecks() {
        authenticateSuperAdmin("root@x.com");

        assertTrue(securityUtils.isSuperAdmin());
        assertTrue(securityUtils.canManageParentForCreate(1L));
        assertTrue(securityUtils.canManageSubChurchTarget(3L));
        assertTrue(securityUtils.hasChurchScope(3L, true));
    }
}
