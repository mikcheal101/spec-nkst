package com.mikkytrionze.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mikkytrionze.auth.roles.domain.model.Role;
import com.mikkytrionze.auth.roles.domain.service.RoleService;
import com.mikkytrionze.auth.user.application.service.PendingRoleGrantService;
import com.mikkytrionze.auth.user.domain.model.PendingRoleGrant;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.PendingRoleGrantRepository;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import com.mikkytrionze.role.application.dto.ERole;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PendingRoleGrantServiceTest {

    @Mock private PendingRoleGrantRepository repository;
    @Mock private UserRepository userRepository;
    @Mock private RoleService roleService;

    @InjectMocks
    private PendingRoleGrantService service;

    private PendingRoleGrant grant(String role) {
        return PendingRoleGrant.builder()
                .memberId(10L)
                .roleName(role)
                .createdAt(Instant.now())
                .build();
    }

    @Test
    void deferIsIdempotentForTheSameMemberAndRole() {
        when(repository.existsByMemberIdAndRoleName(10L, "DEACON")).thenReturn(true);

        service.defer(10L, ERole.DEACON);

        verify(repository, never()).save(any(PendingRoleGrant.class));
    }

    @Test
    void deferPersistsAnAccountlessPromotion() {
        when(repository.existsByMemberIdAndRoleName(10L, "ELDER")).thenReturn(false);

        service.defer(10L, ERole.ELDER);

        ArgumentCaptor<PendingRoleGrant> captor = ArgumentCaptor.forClass(PendingRoleGrant.class);
        verify(repository).save(captor.capture());
        assertEquals(10L, captor.getValue().getMemberId());
        assertEquals("ELDER", captor.getValue().getRoleName());
    }

    @Test
    void applyAddsTheDeferredRoleAndDeletesOnlyResolvedRows() {
        PendingRoleGrant deaconGrant = grant("DEACON");
        PendingRoleGrant elderGrant = grant("ELDER");
        Role deacon = Role.builder().id(1L).name(ERole.DEACON).build();
        User user = User.builder().id(6L).username("linked").build();
        when(repository.findByMemberId(10L)).thenReturn(List.of(deaconGrant, elderGrant));
        when(userRepository.findById(6L)).thenReturn(Optional.of(user));
        when(roleService.findByName(ERole.DEACON)).thenReturn(Optional.of(deacon));
        when(roleService.findByName(ERole.ELDER)).thenReturn(Optional.empty());

        List<ERole> applied = service.apply(10L, 6L);

        assertEquals(List.of(ERole.DEACON), applied);
        assertTrue(user.getRoles().contains(deacon));
        verify(userRepository).save(user);
        ArgumentCaptor<List<PendingRoleGrant>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).deleteAll(captor.capture());
        assertEquals(List.of(deaconGrant), captor.getValue());
    }

    @Test
    void applyDropsAnUnknownRoleButKeepsConfiguredGrantsPending() {
        PendingRoleGrant unknown = grant("NOT_A_ROLE");
        PendingRoleGrant configuredButMissing = grant("DEACON");
        User user = User.builder().id(6L).username("linked").build();
        when(repository.findByMemberId(10L)).thenReturn(List.of(unknown, configuredButMissing));
        when(userRepository.findById(6L)).thenReturn(Optional.of(user));
        when(roleService.findByName(ERole.DEACON)).thenReturn(Optional.empty());

        List<ERole> applied = service.apply(10L, 6L);

        assertTrue(applied.isEmpty());
        verify(userRepository, never()).save(user);
        ArgumentCaptor<List<PendingRoleGrant>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).deleteAll(captor.capture());
        assertEquals(List.of(unknown), captor.getValue());
    }

    @Test
    void applyWithoutAUserKeepsEveryGrantForALaterRetry() {
        when(repository.findByMemberId(10L)).thenReturn(List.of(grant("DEACON")));
        when(userRepository.findById(6L)).thenReturn(Optional.empty());

        assertTrue(service.apply(10L, 6L).isEmpty());
        verify(repository, never()).deleteAll(any());
    }

    @Test
    void applyWithoutAPendingGrantIsANoOp() {
        when(repository.findByMemberId(10L)).thenReturn(List.of());

        assertTrue(service.apply(10L, 6L).isEmpty());
        verify(userRepository, never()).findById(any());
    }

    @Test
    void deferIgnoresMissingIdentifiers() {
        service.defer(null, ERole.DEACON);
        service.defer(10L, null);

        verifyNoInteractions(repository);
    }

    @Test
    void applyIgnoresMissingIdentifiers() {
        assertTrue(service.apply(null, 6L).isEmpty());
        assertTrue(service.apply(10L, null).isEmpty());

        verifyNoInteractions(repository);
    }

    @Test
    void applyInitializesTheRoleSetWhenTheUserHasNone() {
        PendingRoleGrant deaconGrant = grant("DEACON");
        Role deacon = Role.builder().id(1L).name(ERole.DEACON).build();
        User user = User.builder().id(6L).username("linked").build();
        user.setRoles(null);
        when(repository.findByMemberId(10L)).thenReturn(List.of(deaconGrant));
        when(userRepository.findById(6L)).thenReturn(Optional.of(user));
        when(roleService.findByName(ERole.DEACON)).thenReturn(Optional.of(deacon));

        assertEquals(List.of(ERole.DEACON), service.apply(10L, 6L));

        assertEquals(Set.of(deacon), user.getRoles());
        verify(userRepository).save(user);
        verify(repository).deleteAll(List.of(deaconGrant));
    }

    @Test
    void applySkipsARoleTheUserAlreadyHas() {
        PendingRoleGrant deaconGrant = grant("DEACON");
        Role deacon = Role.builder().id(1L).name(ERole.DEACON).build();
        User user = User.builder().id(6L).username("linked")
                .roles(new java.util.HashSet<>(Set.of(deacon))).build();
        when(repository.findByMemberId(10L)).thenReturn(List.of(deaconGrant));
        when(userRepository.findById(6L)).thenReturn(Optional.of(user));
        when(roleService.findByName(ERole.DEACON)).thenReturn(Optional.of(deacon));

        assertEquals(List.of(ERole.DEACON), service.apply(10L, 6L));

        assertEquals(Set.of(deacon), user.getRoles());
        verify(repository).deleteAll(List.of(deaconGrant));
    }

    @Test
    void applyToleratesNullAndIdlessExistingRoles() {
        PendingRoleGrant deaconGrant = grant("DEACON");
        Role deacon = Role.builder().id(1L).name(ERole.DEACON).build();
        Set<Role> existing = new java.util.HashSet<>();
        existing.add(null);
        existing.add(Role.builder().id(null).name(ERole.ELDER).build());
        existing.add(Role.builder().id(99L).name(ERole.ELDER).build());
        User user = User.builder().id(6L).username("linked").roles(existing).build();
        when(repository.findByMemberId(10L)).thenReturn(List.of(deaconGrant));
        when(userRepository.findById(6L)).thenReturn(Optional.of(user));
        when(roleService.findByName(ERole.DEACON)).thenReturn(Optional.of(deacon));

        assertEquals(List.of(ERole.DEACON), service.apply(10L, 6L));

        assertTrue(user.getRoles().contains(deacon));
        verify(userRepository).save(user);
    }

    @Test
    void applyLeavesEveryGrantPendingWhenNoRoleIsConfigured() {
        PendingRoleGrant deaconGrant = grant("DEACON");
        User user = User.builder().id(6L).username("linked").build();
        when(repository.findByMemberId(10L)).thenReturn(List.of(deaconGrant));
        when(userRepository.findById(6L)).thenReturn(Optional.of(user));
        when(roleService.findByName(ERole.DEACON)).thenReturn(Optional.empty());

        assertTrue(service.apply(10L, 6L).isEmpty());

        verify(userRepository, never()).save(any(User.class));
        verify(repository, never()).deleteAll(any());
    }
}
