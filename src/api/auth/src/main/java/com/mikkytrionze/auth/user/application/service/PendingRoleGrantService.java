package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.service.RoleService;
import com.mikkytrionze.auth.user.domain.model.PendingRoleGrant;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.PendingRoleGrantRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.role.application.dto.ERole;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Defers DEACON/ELDER grants for members without a linked login and applies them exactly once
 * when the account link is created. This prevents an accountless promotion from becoming a
 * poison Kafka message (and from silently losing the role).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PendingRoleGrantService {

    private final PendingRoleGrantRepository repository;
    private final UserRepository userRepository;
    private final RoleService roleService;

    /** Persist the grant; safe under at-least-once delivery. */
    @Transactional
    public void defer(Long memberId, ERole roleName) {
        if (memberId == null || roleName == null) {
            return;
        }
        if (repository.existsByMemberIdAndRoleName(memberId, roleName.name())) {
            return;
        }
        repository.save(PendingRoleGrant.builder()
                .memberId(memberId)
                .roleName(roleName.name())
                .createdAt(Instant.now())
                .build());
    }

    /**
     * Apply every deferred grant for the member to the freshly linked account. The caller owns
     * the transaction and the update; this method never publishes another event.
     */
    @Transactional
    public List<ERole> apply(Long memberId, Long userId) {
        if (memberId == null || userId == null) {
            return List.of();
        }
        List<PendingRoleGrant> grants = repository.findByMemberId(memberId);
        if (grants.isEmpty()) {
            return List.of();
        }
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            log.warn("Cannot apply deferred role grants: user {} not found for member {}", userId, memberId);
            return List.of();
        }
        if (user.getRoles() == null) {
            user.setRoles(new java.util.HashSet<>());
        }
        List<ERole> applied = new ArrayList<>();
        List<PendingRoleGrant> resolved = new ArrayList<>();
        for (PendingRoleGrant grant : grants) {
            applyOne(grant, user, applied, resolved);
        }
        if (!applied.isEmpty()) {
            userRepository.save(user);
        }
        // Only resolved rows are removed: a role that is temporarily missing from configuration
        // stays deferred so a later link can still apply it.
        if (!resolved.isEmpty()) {
            repository.deleteAll(resolved);
        }
        return Set.copyOf(applied).stream().toList();
    }

    private void applyOne(PendingRoleGrant grant, User user, List<ERole> applied,
            List<PendingRoleGrant> resolved) {
        ERole roleName;
        try {
            roleName = ERole.valueOf(grant.getRoleName());
        } catch (IllegalArgumentException unknownRole) {
            log.warn("Dropping deferred grant for unknown role {}", grant.getRoleName());
            resolved.add(grant);
            return;
        }
        Role role = roleService.findByName(roleName).orElse(null);
        if (role == null) {
            log.warn("Deferred role {} is not configured; leaving grant pending", roleName);
            return;
        }
        boolean alreadyGranted = user.getRoles().stream()
                .anyMatch(existing -> existing != null && existing.getId() != null
                        && existing.getId().equals(role.getId()));
        if (!alreadyGranted) {
            user.getRoles().add(role);
        }
        applied.add(roleName);
        resolved.add(grant);
    }
}
