package com.mikkytrionze.auth.user.api;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.service.RoleService;
import com.mikkytrionze.auth.user.api.request.InternalProvisionRequest;
import com.mikkytrionze.auth.user.api.request.InternalRelinkRequest;
import com.mikkytrionze.auth.user.api.response.InternalProvisionResponse;
import com.mikkytrionze.auth.user.api.response.InternalRelinkResponse;
import com.mikkytrionze.auth.user.application.service.CanonicalUsernameResolver;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.MemberLinkService;
import com.mikkytrionze.auth.user.application.service.TemporaryCredentialService.TemporaryCredential;
import com.mikkytrionze.auth.user.domain.model.AccountStatus;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.MemberUserLinkRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.role.application.dto.ERole;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The only account/credential creation path and the only {@code user-updated} publisher.
 * Reachable only on the private network behind {@code InternalServiceTokenFilter}.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/v1/credentials")
public class InternalCredentialController {

    private final UserRepository userRepository;
    private final RoleService roleService;
    private final CredentialLifecycleService credentialLifecycleService;
    private final MemberLinkService memberLinkService;
    private final CanonicalUsernameResolver canonicalUsernameResolver;
    private final MemberUserLinkRepository memberUserLinkRepository;

    @PostMapping("/provision")
    public ResponseEntity<InternalProvisionResponse> provision(@Valid @RequestBody InternalProvisionRequest request) {
        String canonical = canonicalUsernameResolver.resolve(request.username());
        if (canonical.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "username is required");
        }

        User existing = userRepository.findByUsername(canonical).orElse(null);
        if (existing == null) {
            User created = User.builder()
                    .username(canonical)
                    .accountStatus(AccountStatus.ACTIVE)
                    .rootSuperAdmin(false)
                    .permissionEpoch(0L)
                    .provisionedMemberId(request.memberId())
                    .roles(new HashSet<>(resolveRoles(request.roles())))
                    .permissions(new HashSet<>())
                    .build();
            TemporaryCredential credential = credentialLifecycleService.issue(created, null,
                    "internal", "MEMBER_CREATED");
            return ResponseEntity.ok(new InternalProvisionResponse(created.getId(), created.getUsername(),
                    credential.plaintext(), credential.expiresAt(), "ISSUED", false));
        }

        if (existing.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new ApiException(HttpStatus.CONFLICT, "IDENTITY_CONFLICT",
                    "The canonical username is not available for this member");
        }

        if (memberUserLinkRepository.existsByUserIdAndMemberIdNot(existing.getId(),
                request.memberId())) {
            throw new ApiException(HttpStatus.CONFLICT, "IDENTITY_CONFLICT",
                    "The canonical username is already linked to another member");
        }

        boolean provisionedForThisMember = request.memberId() != null
                && request.memberId().equals(existing.getProvisionedMemberId());
        boolean alreadyLinkedToThisMember = memberUserLinkRepository
                .existsByUserIdAndMemberId(existing.getId(), request.memberId());
        boolean hasIssuedCredential = existing.getPassword() != null && !existing.getPassword().isBlank()
                && existing.getPasswordIssuedAt() != null;

        if (requiresOwnershipVerification(existing, request.memberId(), provisionedForThisMember,
                alreadyLinkedToThisMember, hasIssuedCredential)) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_LINK_REQUIRES_VERIFICATION",
                    "An account already exists for this username and requires ownership verification");
        }

        if (hasIssuedCredential) {
            if (alreadyLinkedToThisMember && existing.getProvisionedMemberId() == null) {
                existing.setProvisionedMemberId(request.memberId());
                userRepository.save(existing);
            }
            // Repeat or rotated/expired credential: report authoritative status without plaintext.
            return ResponseEntity.ok(new InternalProvisionResponse(existing.getId(), existing.getUsername(),
                    null, existing.getTemporaryPasswordExpiresAt(), "ISSUED", true));
        }

        // Existing credential-less (legacy/interrupted) account: complete it once. This is the
        // interrupted-provisioning path for the same member, so bind the proof before issuing.
        existing.setProvisionedMemberId(request.memberId());
        existing.setRoles(new HashSet<>(resolveRoles(request.roles())));
        TemporaryCredential credential = credentialLifecycleService.issue(existing, null,
                "internal", "MEMBER_CREATED");
        return ResponseEntity.ok(new InternalProvisionResponse(existing.getId(), existing.getUsername(),
                credential.plaintext(), credential.expiresAt(), "ISSUED", false));
    }

    @PostMapping("/relink")
    public ResponseEntity<InternalRelinkResponse> relink(@Valid @RequestBody InternalRelinkRequest request) {
        String canonical = canonicalUsernameResolver.resolve(request.username());
        User user = userRepository.findByUsername(canonical)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "IDENTITY_NOT_FOUND",
                        "No account exists for the canonical username yet"));
        boolean linkedToThisMember = memberUserLinkRepository.existsByUserIdAndMemberId(
                user.getId(), request.memberId());
        boolean provisionedForThisMember = request.memberId() != null
                && request.memberId().equals(user.getProvisionedMemberId());
        if (!linkedToThisMember && !provisionedForThisMember) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_LINK_REQUIRES_VERIFICATION",
                    "An account already exists for this username and requires ownership verification");
        }
        MemberLinkService.LinkResult result = memberLinkService.link(request.memberId(), user.getId());
        return ResponseEntity.ok(new InternalRelinkResponse(result.userId(), result.memberId(),
                result.linked(), result.replayed()));
    }

    // A credential-less placeholder for another member must not be rebound silently;
    // only the same member may resume interrupted provisioning. An issued credential is
    // never attached to a new member without out-of-band ownership verification.
    private static boolean requiresOwnershipVerification(User existing, Long memberId,
            boolean provisionedForThisMember, boolean alreadyLinkedToThisMember,
            boolean hasIssuedCredential) {
        if (hasIssuedCredential && !provisionedForThisMember && !alreadyLinkedToThisMember) {
            return true;
        }
        return existing.getProvisionedMemberId() != null
                && !existing.getProvisionedMemberId().equals(memberId)
                && !alreadyLinkedToThisMember;
    }

    private Set<Role> resolveRoles(java.util.List<String> roleNames) {        if (roleNames == null || roleNames.isEmpty()) {
            return Set.of();
        }
        return roleNames.stream().map(name -> {
            try {
                return roleService.findByName(ERole.valueOf(name.toUpperCase(java.util.Locale.ROOT)))
                        .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "ROLE_INVALID",
                                "Role not found"));
            } catch (IllegalArgumentException invalid) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "ROLE_INVALID", "Role not found");
            }
        }).collect(Collectors.toSet());
    }
}
