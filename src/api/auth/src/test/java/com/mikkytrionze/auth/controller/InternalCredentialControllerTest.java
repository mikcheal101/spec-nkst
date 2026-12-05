package com.mikkytrionze.auth.controller;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.service.RoleService;
import com.mikkytrionze.auth.user.api.InternalCredentialController;
import com.mikkytrionze.auth.user.api.request.InternalProvisionRequest;
import com.mikkytrionze.auth.user.api.request.InternalRelinkRequest;
import com.mikkytrionze.auth.user.api.response.InternalProvisionResponse;
import com.mikkytrionze.auth.user.api.response.InternalRelinkResponse;
import com.mikkytrionze.auth.user.application.service.CanonicalUsernameResolver;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.MemberLinkService;
import com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.role.application.dto.ERole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * T131. The internal provisioning surface is the only credential-creation path and every branch
 * returns an authoritative status without leaking state.
 */
@ExtendWith(MockitoExtension.class)
class InternalCredentialControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");

    @Mock UserRepository userRepository;
    @Mock RoleService roleService;
    @Mock CredentialLifecycleService credentialLifecycleService;
    @Mock MemberLinkService memberLinkService;
    @Mock MemberUserLinkRepository memberUserLinkRepository;

    private InternalCredentialController controller;

    @BeforeEach
    void setUp() {
        controller = new InternalCredentialController(userRepository, roleService,
                credentialLifecycleService, memberLinkService,
                new CanonicalUsernameResolver(new PhoneNumberNormalizer()),
                memberUserLinkRepository);
    }

    private TemporaryCredential credential() {
        return new TemporaryCredential("Temp!Passw0rd1", "hashed", NOW, NOW.plusSeconds(86_400));
    }

    private InternalProvisionRequest request(String username, List<String> roles) {
        return new InternalProvisionRequest(10L, username, roles);
    }

    @Test
    void rejectsABlankCanonicalUsername() {
        ApiException ex = assertThrows(ApiException.class,
                () -> controller.provision(request("   ", List.of("MEMBER_UNBAPTISED"))));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("VALIDATION_ERROR", ex.getCode());
        verify(userRepository, never()).findByUsername(any());
    }

    @Test
    void createsANewAccountWithResolvedRolesAndAnIssuedCredential() {
        Role role = Role.builder().name(ERole.MEMBER_UNBAPTISED).build();
        when(userRepository.findByUsername("0240000001")).thenReturn(Optional.empty());
        when(roleService.findByName(ERole.MEMBER_UNBAPTISED)).thenReturn(Optional.of(role));
        when(credentialLifecycleService.issue(any(User.class), eq(null), eq("internal"),
                eq("MEMBER_CREATED"))).thenAnswer(invocation -> {
                    User created = invocation.getArgument(0);
                    created.setId(99L);
                    return credential();
                });

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                request("024 000 0001", List.of("MEMBER_UNBAPTISED")));

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(99L, response.getBody().userId());
        assertEquals("0240000001", response.getBody().username());
        assertEquals("Temp!Passw0rd1", response.getBody().temporaryPassword());
        assertFalse(response.getBody().replayed());
        ArgumentCaptor<User> created = ArgumentCaptor.forClass(User.class);
        verify(credentialLifecycleService).issue(created.capture(), eq(null), eq("internal"),
                eq("MEMBER_CREATED"));
        assertEquals(Set.of(role), created.getValue().getRoles());
        assertEquals(AccountStatus.ACTIVE, created.getValue().getAccountStatus());
        assertFalse(created.getValue().isRootSuperAdmin());
    }

    @Test
    void createsANewCredentialWithoutRolesWhenNoneAreSupplied() {
        when(userRepository.findByUsername("legacy")).thenReturn(Optional.empty());
        when(credentialLifecycleService.issue(any(User.class), eq(null), eq("internal"),
                eq("MEMBER_CREATED"))).thenReturn(credential());

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                request("legacy", null));

        assertEquals(200, response.getStatusCode().value());
        ArgumentCaptor<User> created = ArgumentCaptor.forClass(User.class);
        verify(credentialLifecycleService).issue(created.capture(), eq(null), eq("internal"),
                eq("MEMBER_CREATED"));
        assertTrue(created.getValue().getRoles().isEmpty());
    }

    @Test
    void rejectsAnExistingNonActiveIdentity() {
        when(userRepository.findByUsername("archived")).thenReturn(Optional.of(
                User.builder().id(3L).username("archived").accountStatus(AccountStatus.DISABLED).build()));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.provision(request("archived", List.of("MEMBER_UNBAPTISED"))));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("IDENTITY_CONFLICT", ex.getCode());
        verify(credentialLifecycleService, never()).issue(any(), any(), any(), any());
    }

    @Test
    void reportsAnExistingIssuedCredentialWithoutPlaintext() {
        User existing = User.builder().id(5L).username("0240000002").accountStatus(AccountStatus.ACTIVE)
                .password("hash").passwordIssuedAt(NOW).temporaryPasswordExpiresAt(NOW.plusSeconds(60))
                .provisionedMemberId(10L)
                .build();
        when(userRepository.findByUsername("0240000002")).thenReturn(Optional.of(existing));

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                request("0240000002", List.of("MEMBER_UNBAPTISED")));

        assertNotNull(response.getBody());
        assertNull(response.getBody().temporaryPassword());
        assertTrue(response.getBody().replayed());
        verify(credentialLifecycleService, never()).issue(any(), any(), any(), any());
    }

    @Test
    void refusesToSilentlyLinkAnExistingActiveAccountByPhone() {
        User existing = User.builder().id(11L).username("0240000007").accountStatus(AccountStatus.ACTIVE)
                .password("hash").passwordIssuedAt(NOW).temporaryPasswordExpiresAt(NOW.plusSeconds(60))
                .roles(new java.util.HashSet<>())
                .build();
        when(userRepository.findByUsername("0240000007")).thenReturn(Optional.of(existing));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.provision(request("0240000007", List.of("MEMBER_UNBAPTISED"))));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("ACCOUNT_LINK_REQUIRES_VERIFICATION", ex.getCode());
        verify(memberLinkService, never()).link(any(), any());
        verify(credentialLifecycleService, never()).issue(any(), any(), any(), any());
        assertTrue(existing.getRoles().isEmpty());
    }

    @Test
    void rejectsAnActiveIdentityAlreadyLinkedToADifferentMember() {
        User existing = User.builder().id(7L).username("0240000004").accountStatus(AccountStatus.ACTIVE)
                .password("hash").passwordIssuedAt(NOW).temporaryPasswordExpiresAt(NOW.plusSeconds(60))
                .build();
        when(userRepository.findByUsername("0240000004")).thenReturn(Optional.of(existing));
        when(memberUserLinkRepository.existsByUserIdAndMemberIdNot(7L, 10L)).thenReturn(true);

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.provision(request("0240000004", List.of("MEMBER_UNBAPTISED"))));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("IDENTITY_CONFLICT", ex.getCode());
        verify(credentialLifecycleService, never()).issue(any(), any(), any(), any());
    }

    @Test
    void completesAnExistingCredentialLessAccountOnce() {
        User existing = User.builder().id(6L).username("0240000003").accountStatus(AccountStatus.ACTIVE)
                .password("").passwordIssuedAt(null).build();
        Role role = Role.builder().name(ERole.MEMBER_UNBAPTISED).build();
        when(userRepository.findByUsername("0240000003")).thenReturn(Optional.of(existing));
        when(roleService.findByName(ERole.MEMBER_UNBAPTISED)).thenReturn(Optional.of(role));
        when(credentialLifecycleService.issue(eq(existing), eq(null), eq("internal"),
                eq("MEMBER_CREATED"))).thenReturn(credential());

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                request("0240000003", List.of("MEMBER_UNBAPTISED")));

        assertNotNull(response.getBody());
        assertEquals("Temp!Passw0rd1", response.getBody().temporaryPassword());
        assertFalse(response.getBody().replayed());
        assertEquals(Set.of(role), existing.getRoles());
    }

    @Test
    void refusesToRebindACredentiallessAccountProvisionedForAnotherMember() {
        User existing = User.builder().id(12L).username("0240000008").accountStatus(AccountStatus.ACTIVE)
                .password(null).passwordIssuedAt(null).provisionedMemberId(11L).build();
        when(userRepository.findByUsername("0240000008")).thenReturn(Optional.of(existing));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.provision(request("0240000008", List.of("MEMBER_UNBAPTISED"))));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("ACCOUNT_LINK_REQUIRES_VERIFICATION", ex.getCode());
        assertEquals(11L, existing.getProvisionedMemberId());
        verify(credentialLifecycleService, never()).issue(any(), any(), any(), any());
    }

    @Test
    void rejectsAnUnknownRoleName() {
        when(userRepository.findByUsername("legacy")).thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.provision(request("legacy", List.of("NOT_A_ROLE"))));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("ROLE_INVALID", ex.getCode());
        verify(credentialLifecycleService, never()).issue(any(), any(), any(), any());
    }

    @Test
    void anAccountWithAnIssuedHashButNoIssueTimestampIsCompletedAgain() {
        User existing = User.builder().id(8L).username("0240000004").accountStatus(AccountStatus.ACTIVE)
                .password("hash").passwordIssuedAt(null).build();
        when(userRepository.findByUsername("0240000004")).thenReturn(Optional.of(existing));
        when(credentialLifecycleService.issue(eq(existing), eq(null), eq("internal"),
                eq("MEMBER_CREATED"))).thenReturn(credential());

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                request("0240000004", List.of()));

        assertNotNull(response.getBody());
        assertEquals("Temp!Passw0rd1", response.getBody().temporaryPassword());
        assertFalse(response.getBody().replayed());
        assertTrue(existing.getRoles().isEmpty());
    }

    @Test
    void anAccountWithoutAnyStoredHashIsCompletedAgain() {
        User existing = User.builder().id(9L).username("0240000005").accountStatus(AccountStatus.ACTIVE)
                .password(null).passwordIssuedAt(null).build();
        when(userRepository.findByUsername("0240000005")).thenReturn(Optional.of(existing));
        when(credentialLifecycleService.issue(eq(existing), eq(null), eq("internal"),
                eq("MEMBER_CREATED"))).thenReturn(credential());

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                request("0240000005", List.of()));

        assertNotNull(response.getBody());
        assertFalse(response.getBody().replayed());
    }

    @Test
    void rejectsAKnownRoleEnumThatIsMissingFromTheDatabase() {
        when(userRepository.findByUsername("legacy")).thenReturn(Optional.empty());
        when(roleService.findByName(ERole.MEMBER_UNBAPTISED)).thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.provision(request("legacy", List.of("MEMBER_UNBAPTISED"))));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("ROLE_INVALID", ex.getCode());
    }

    @Test
    void relinkRequiresAnExistingAccount() {
        when(userRepository.findByUsername("0240000009")).thenReturn(Optional.empty());

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.relink(new InternalRelinkRequest(10L, "0240000009")));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals("IDENTITY_NOT_FOUND", ex.getCode());
        verify(memberLinkService, never()).link(any(), any());
    }

    @Test
    void relinkReturnsTheLinkOutcome() {
        User existing = User.builder().id(7L).username("0240000009").provisionedMemberId(10L).build();
        when(userRepository.findByUsername("0240000009")).thenReturn(Optional.of(existing));
        when(memberLinkService.link(10L, 7L))
                .thenReturn(new MemberLinkService.LinkResult(7L, 10L, true, false));

        ResponseEntity<InternalRelinkResponse> response = controller.relink(
                new InternalRelinkRequest(10L, "0240000009"));

        assertNotNull(response.getBody());
        assertEquals(7L, response.getBody().userId());
        assertEquals(10L, response.getBody().memberId());
        assertTrue(response.getBody().linked());
        assertFalse(response.getBody().replayed());
    }

    @Test
    void completesACredentiallessAccountWhenTheRequestHasNoMemberId() {
        User existing = User.builder().id(14L).username("legacy").accountStatus(AccountStatus.ACTIVE)
                .password(null).passwordIssuedAt(null).build();
        when(userRepository.findByUsername("legacy")).thenReturn(Optional.of(existing));
        when(credentialLifecycleService.issue(eq(existing), eq(null), eq("internal"),
                eq("MEMBER_CREATED"))).thenReturn(credential());

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                new InternalProvisionRequest(null, "legacy", List.of()));

        assertNotNull(response.getBody());
        assertNull(existing.getProvisionedMemberId());
        assertFalse(response.getBody().replayed());
    }

    @Test
    void resumesAnInterruptedProvisioningForTheSameLinkedMember() {
        User existing = User.builder().id(15L).username("0240000008").accountStatus(AccountStatus.ACTIVE)
                .password(null).passwordIssuedAt(null).provisionedMemberId(11L).build();
        when(userRepository.findByUsername("0240000008")).thenReturn(Optional.of(existing));
        when(memberUserLinkRepository.existsByUserIdAndMemberId(15L, 10L)).thenReturn(true);
        when(credentialLifecycleService.issue(eq(existing), eq(null), eq("internal"),
                eq("MEMBER_CREATED"))).thenReturn(credential());

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                request("0240000008", List.of()));

        assertNotNull(response.getBody());
        assertEquals(10L, existing.getProvisionedMemberId());
        assertFalse(response.getBody().replayed());
    }

    @Test
    void bindsAnExistingIssuedAccountAlreadyLinkedToTheSameMember() {
        User existing = User.builder().id(16L).username("0240000010").accountStatus(AccountStatus.ACTIVE)
                .password("hash").passwordIssuedAt(NOW).temporaryPasswordExpiresAt(NOW.plusSeconds(60))
                .build();
        when(userRepository.findByUsername("0240000010")).thenReturn(Optional.of(existing));
        when(memberUserLinkRepository.existsByUserIdAndMemberId(16L, 10L)).thenReturn(true);

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                request("0240000010", List.of("MEMBER_UNBAPTISED")));

        assertNotNull(response.getBody());
        assertTrue(response.getBody().replayed());
        assertEquals(10L, existing.getProvisionedMemberId());
        verify(userRepository).save(existing);
    }

    @Test
    void relinkRejectsANullMemberId() {
        User existing = User.builder().id(7L).username("0240000009").provisionedMemberId(10L).build();
        when(userRepository.findByUsername("0240000009")).thenReturn(Optional.of(existing));

        ApiException ex = assertThrows(ApiException.class,
                () -> controller.relink(new InternalRelinkRequest(null, "0240000009")));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("ACCOUNT_LINK_REQUIRES_VERIFICATION", ex.getCode());
        verify(memberLinkService, never()).link(any(), any());
    }
}
