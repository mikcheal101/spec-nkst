package com.mikkytrionze.churchmanagement.church.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.exception.ResourceNotFoundException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

/** Round-5 push: reachable update-path misses in {@link ChurchServiceImpl}. */
@ExtendWith(MockitoExtension.class)
class CovPushChurchRound5UpdateTest {

    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private ChurchCreateAuditService churchCreateAuditService;
    @Mock private ChurchResponseCache churchResponseCache;

    private ChurchServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ChurchServiceImpl(churchRepository, securityUtils, churchCreateAuditService, churchResponseCache);
    }

    @Test
    void nonSuperAdminReparent_denied() {
        Church existing = church(10L, "Kidz", "ACTIVE", parent(1L));
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));

        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> service.updateChurch(10L, req("Kidz", "Addr", 2L, null)));
        assertEquals("Only super admins can re-parent churches", ex.getMessage());
        verify(churchRepository, never()).save(any(Church.class));
    }

    @Test
    void reparentToMissingParent_throwsNotFound() {
        Church existing = church(10L, "Kidz", "ACTIVE", parent(1L));
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.findById(9L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> service.updateChurch(10L, req("Kidz", "Addr", 9L, null)));
        assertEquals("Parent church not found: 9", ex.getMessage());
    }

    @Test
    void reparentToInactiveParent_throws() {
        Church existing = church(10L, "Kidz", "ACTIVE", parent(1L));
        Church inactive = church(9L, "Old", "INACTIVE", null);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.findById(9L)).thenReturn(Optional.of(inactive));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.updateChurch(10L, req("Kidz", "Addr", 9L, null)));
        assertEquals("Parent church must be active", ex.getMessage());
    }

    @Test
    void clearParentAsSuperAdmin_becomesParentChurch() {
        Church existing = church(10L, "Root", "ACTIVE", parent(1L));
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.save(any(Church.class))).thenAnswer(i -> i.getArgument(0));

        var response = service.updateChurch(10L, req("Root", "Addr", null, null));

        ArgumentCaptor<Church> saved = ArgumentCaptor.forClass(Church.class);
        verify(churchRepository).save(saved.capture());
        assertNull(saved.getValue().getParentChurch());
        assertEquals("PARENT", response.getChurchType());
        assertNull(response.getParentChurch());
    }

    @Test
    void duplicateUnderSameParent_throwsSubchurchDuplicate() {
        Church existing = church(10L, "Kidz", "ACTIVE", parent(1L));
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.existsDuplicateNameInParentExcludingId(eq(1L), eq("Clash"), eq(10L))).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateChurch(10L, req("Clash", "Addr", 1L, null)));
        assertEquals("SUBCHURCH_DUPLICATE", ex.getCode());
        assertEquals("A sub-church with the same name already exists under the selected parent church.", ex.getMessage());
    }

    @Test
    void duplicateTopLevel_throwsChurchDuplicate() {
        Church existing = church(10L, "Root", "ACTIVE", null);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.existsDuplicateNameInParentExcludingId(isNull(), eq("Clash"), eq(10L))).thenReturn(true);

        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.updateChurch(10L, req("Clash", "Addr", null, null)));
        assertEquals("CHURCH_DUPLICATE", ex.getCode());
        assertEquals("A church with the same name already exists.", ex.getMessage());
    }

    @Test
    void nullCurrentStatus_defaultsToActive() {
        Church existing = church(10L, "Root", null, null);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.save(any(Church.class))).thenAnswer(i -> i.getArgument(0));

        var response = service.updateChurch(10L, req("Root", "Addr", null, "suspended"));

        assertEquals("SUSPENDED", response.getStatus());
    }

    @Test
    void sameStatus_isNoopSuccess() {
        Church existing = church(10L, "Root", "ACTIVE", null);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.save(any(Church.class))).thenAnswer(i -> i.getArgument(0));

        var response = service.updateChurch(10L, req("Root", "Addr", null, "active"));

        assertEquals("ACTIVE", response.getStatus());
    }

    @Test
    void suspendedToActive_allowsAndSkipsCascade() {
        Church child = church(2L, "Sub", "INACTIVE", null);
        Church existing = church(10L, "Root", "SUSPENDED", parent(1L));
        existing.setSubChurches(new ArrayList<>(List.of(child)));
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.save(any(Church.class))).thenAnswer(i -> i.getArgument(0));

        var response = service.updateChurch(10L, req("Root", "Addr", 1L, "ACTIVE"));

        assertEquals("ACTIVE", response.getStatus());
        assertEquals("INACTIVE", child.getStatus());
    }

    @Test
    void inactiveToArchived_allows() {
        Church existing = church(10L, "Root", "INACTIVE", null);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.save(any(Church.class))).thenAnswer(i -> i.getArgument(0));

        var response = service.updateChurch(10L, req("Root", "Addr", null, "archived"));

        assertEquals("ARCHIVED", response.getStatus());
    }

    @Test
    void unknownCurrentStatus_throwsInvalidTransition() {
        Church existing = church(10L, "Root", "QUARANTINED", null);
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.updateChurch(10L, req("Root", "Addr", null, "active")));
        assertEquals("Invalid church status transition: QUARANTINED -> ACTIVE", ex.getMessage());
        verify(churchRepository, never()).save(any(Church.class));
    }

    @Test
    void deactivate_cascadesOnlyToAllowedSubChurches() {
        Church allowed = church(2L, "A", "ACTIVE", null);
        Church blocked = church(3L, "B", "ARCHIVED", null);
        Church existing = church(10L, "Root", "ACTIVE", parent(1L));
        existing.setSubChurches(new ArrayList<>(List.of(allowed, blocked)));
        when(churchRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(churchRepository.save(any(Church.class))).thenAnswer(i -> i.getArgument(0));

        var response = service.updateChurch(10L, req("Root", "Addr", 1L, "suspended"));

        assertEquals("SUSPENDED", response.getStatus());
        assertEquals("SUSPENDED", allowed.getStatus());
        assertEquals("ARCHIVED", blocked.getStatus());
    }

    private static Church parent(long id) {
        return church(id, "Parent", "ACTIVE", null);
    }

    private static Church church(long id, String name, String status, Church parent) {
        return Church.builder().id(id).name(name).address("Addr").status(status).parentChurch(parent).build();
    }

    private static ChurchRequest req(String name, String address, Long parentId, String status) {
        return ChurchRequest.builder().name(name).address(address).parentChurchId(parentId).status(status).build();
    }
}
