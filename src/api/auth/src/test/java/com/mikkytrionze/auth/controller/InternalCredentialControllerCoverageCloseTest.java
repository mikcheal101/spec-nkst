package com.mikkytrionze.auth.controller;

import com.mikkytrionze.auth.roles.domain.service.RoleService;
import com.mikkytrionze.auth.user.api.InternalCredentialController;
import com.mikkytrionze.auth.user.api.request.InternalProvisionRequest;
import com.mikkytrionze.auth.user.api.request.InternalRelinkRequest;
import com.mikkytrionze.auth.user.api.response.InternalProvisionResponse;
import com.mikkytrionze.auth.user.api.response.InternalRelinkResponse;
import com.mikkytrionze.auth.user.application.service.CanonicalUsernameResolver;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.MemberLinkService;
import com.mikkytrionze.auth.user.application.service.MemberLinkService.LinkResult;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Coverage-close tests for {@link InternalCredentialController}: the
 * already-linked-but-unbound replay branch and the null-member relink branch.
 */
@ExtendWith(MockitoExtension.class)
class InternalCredentialControllerCoverageCloseTest {

    @Mock UserRepository userRepository;
    @Mock RoleService roleService;
    @Mock CredentialLifecycleService credentialLifecycleService;
    @Mock MemberLinkService memberLinkService;
    @Mock CanonicalUsernameResolver canonicalUsernameResolver;
    @Mock MemberUserLinkRepository memberUserLinkRepository;

    private InternalCredentialController controller;

    @BeforeEach
    void setUp() {
        controller = new InternalCredentialController(userRepository, roleService,
                credentialLifecycleService, memberLinkService, canonicalUsernameResolver,
                memberUserLinkRepository);
    }

    @Test
    void provision_withLinkedUserAndUnboundSlot_bindsAndReplays() {
        when(canonicalUsernameResolver.resolve("member")).thenReturn("member");
        User existing = User.builder().id(7L).username("member")
                .password("hash").passwordIssuedAt(Instant.now())
                .accountStatus(AccountStatus.ACTIVE)
                .provisionedMemberId(null)
                .credentialStateVersion(1L)
                .build();
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(existing));
        when(memberUserLinkRepository.existsByUserIdAndMemberIdNot(7L, 42L)).thenReturn(false);
        when(memberUserLinkRepository.existsByUserIdAndMemberId(7L, 42L)).thenReturn(true);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<InternalProvisionResponse> response = controller.provision(
                new InternalProvisionRequest(42L, "member", List.of()));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().replayed());
        assertNull(response.getBody().temporaryPassword());
        assertEquals(42L, existing.getProvisionedMemberId());
        verify(userRepository).save(existing);
    }

    @Test
    void relink_withNullMemberIdButLinkedAccount_links() {
        when(canonicalUsernameResolver.resolve("member")).thenReturn("member");
        User user = User.builder().id(7L).username("member")
                .accountStatus(AccountStatus.ACTIVE)
                .provisionedMemberId(42L)
                .credentialStateVersion(1L)
                .build();
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(memberUserLinkRepository.existsByUserIdAndMemberId(eq(7L), isNull()))
                .thenReturn(true);
        when(memberLinkService.link(isNull(), eq(7L)))
                .thenReturn(new LinkResult(7L, null, true, false));

        ResponseEntity<InternalRelinkResponse> response = controller.relink(
                new InternalRelinkRequest(null, "member"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().linked());
    }
}
