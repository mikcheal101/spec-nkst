package com.mikkytrionze.churchmanagement.church.application.service;

import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.api.response.ChurchResponse;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChurchServiceScopeGovernanceTest {

    @Mock ChurchRepository churchRepository;
    @Mock SecurityUtils securityUtils;
    @Mock ChurchCreateAuditService churchCreateAuditService;
    @Mock ChurchResponseCache churchResponseCache;
    ChurchServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ChurchServiceImpl(churchRepository, securityUtils, churchCreateAuditService, churchResponseCache);
        SecurityContextHolder.clearContext();
    }

    @Test
    void getChurch_deniesWhenScopeMissing() {
        doThrow(new AccessDeniedException("Church scope denied")).when(securityUtils).assertChurchScope(5L);
        assertThrows(AccessDeniedException.class, () -> service.getChurch(5L));
        verify(churchResponseCache, never()).load(anyLong());
    }

    @Test
    void getChurches_queriesRepositoryWithScopedIdsForNonSuperAdmin() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("u","n", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        PageRequest pageable = PageRequest.of(0,10);
        Church a = Church.builder().id(1L).name("A").address("a").status("ACTIVE").build();
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L));
        when(churchRepository.findByIdIn(Set.of(1L), pageable)).thenReturn(new PageImpl<>(List.of(a), pageable, 1));

        Page<ChurchResponse> result = service.getChurches(pageable);

        assertEquals(1, result.getTotalElements());
        assertEquals(1L, result.getContent().getFirst().getId());
        verify(churchRepository).findByIdIn(Set.of(1L), pageable);
        verify(churchRepository, never()).findAll(any(PageRequest.class));
    }

    @Test
    void createChurch_rejectsInactiveParent() {
        Church parent = Church.builder().id(10L).name("P").address("p").status("SUSPENDED").build();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(churchRepository.findById(10L)).thenReturn(Optional.of(parent));
        ChurchRequest req = ChurchRequest.builder().name("Child").address("addr").parentChurchId(10L).build();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.createChurch(req));
        assertTrue(ex.getMessage().contains("Parent church must be active"));
        verify(churchRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateChurch_rejectsInvalidStatusTransition() {
        Church existing = Church.builder().id(1L).name("A").address("a").status("ARCHIVED").build();
        when(churchRepository.findById(1L)).thenReturn(Optional.of(existing));
        ChurchRequest req = ChurchRequest.builder().name("A").address("a").status("ACTIVE").build();

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.updateChurch(1L, req));
        assertTrue(ex.getMessage().contains("Invalid church status transition"));
    }

    @Test
    void updateChurch_appliesAllowedTransition() {
        Church existing = Church.builder().id(1L).name("A").address("a").status("ACTIVE").build();
        when(churchRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(churchRepository.existsDuplicateNameInParentExcludingId(isNull(), eq("A"), eq(1L))).thenReturn(false);
        when(churchRepository.save(any(Church.class))).thenAnswer(i -> i.getArgument(0));
        ChurchRequest req = ChurchRequest.builder().name("A").address("a2").status("SUSPENDED").build();

        service.updateChurch(1L, req);
        var captor = org.mockito.ArgumentCaptor.forClass(Church.class);
        verify(churchRepository).save(captor.capture());
        assertEquals("SUSPENDED", captor.getValue().getStatus());
    }

    @Test
    void createChurch_rejectsParentChurchCreationForNonSuperAdmin() {
        ChurchRequest req = ChurchRequest.builder().name("Root").address("addr").build();

        AccessDeniedException ex = assertThrows(AccessDeniedException.class, () -> service.createChurch(req));

        assertTrue(ex.getMessage().contains("Only super admins"));
        verify(churchRepository, never()).saveAndFlush(any());
    }

    @Test
    void createChurch_rejectsUnmanagedParentAtSubmitTime() {
        Church parent = Church.builder().id(10L).name("P").address("p").status("ACTIVE").build();
        when(churchRepository.findById(10L)).thenReturn(Optional.of(parent));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.hasChurchScope(10L, true)).thenReturn(true);
        when(securityUtils.canManageParentForCreate(10L)).thenReturn(false);
        ChurchRequest req = ChurchRequest.builder().name("Child").address("addr").parentChurchId(10L).build();

        assertThrows(AccessDeniedException.class, () -> service.createChurch(req));

        verify(churchRepository, never()).saveAndFlush(any());
        var auditCaptor = org.mockito.ArgumentCaptor.forClass(ChurchCreateAuditService.ChurchCreateAudit.class);
        verify(churchCreateAuditService).record(auditCaptor.capture());
        assertEquals("FAILURE", auditCaptor.getValue().outcome());
        assertEquals("AUTHZ_FORBIDDEN", auditCaptor.getValue().reasonCode());
    }

    @Test
    void createChurch_rejectsParentScopedDuplicateAndAuditsFailure() {
        Church parent = Church.builder().id(10L).name("P").address("p").status("ACTIVE").build();
        when(churchRepository.findById(10L)).thenReturn(Optional.of(parent));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.hasChurchScope(10L, true)).thenReturn(true);
        when(securityUtils.canManageParentForCreate(10L)).thenReturn(true);
        when(churchRepository.existsDuplicateNameInParent(10L, " child ")).thenReturn(true);
        ChurchRequest req = ChurchRequest.builder().name(" child ").address("addr").parentChurchId(10L).build();

        ConflictException ex = assertThrows(ConflictException.class, () -> service.createChurch(req));

        assertEquals("SUBCHURCH_DUPLICATE", ex.getCode());
        verify(churchRepository, never()).saveAndFlush(any());
        var auditCaptor = org.mockito.ArgumentCaptor.forClass(ChurchCreateAuditService.ChurchCreateAudit.class);
        verify(churchCreateAuditService).record(auditCaptor.capture());
        assertEquals("FAILURE", auditCaptor.getValue().outcome());
        assertEquals("SUBCHURCH_DUPLICATE", auditCaptor.getValue().reasonCode());
    }

    @Test
    void createChurch_allowsAdminParentScopeAndAuditsSuccess() {
        Church parent = Church.builder().id(10L).name("P").address("p").status("ACTIVE").build();
        when(churchRepository.findById(10L)).thenReturn(Optional.of(parent));
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.hasChurchScope(10L, true)).thenReturn(true);
        when(securityUtils.canManageParentForCreate(10L)).thenReturn(true);
        when(churchRepository.existsDuplicateNameInParent(10L, " Branch ")).thenReturn(false);
        when(churchRepository.saveAndFlush(any(Church.class))).thenAnswer(i -> {
            Church c = i.getArgument(0);
            c.setId(11L);
            return c;
        });
        ChurchRequest req = ChurchRequest.builder().name(" Branch ").address("addr").parentChurchId(10L).build();

        ChurchResponse response = service.createChurch(req);

        assertEquals(11L, response.getId());
        assertEquals("SUB_CHURCH", response.getChurchType());
        var churchCaptor = org.mockito.ArgumentCaptor.forClass(Church.class);
        verify(churchRepository).saveAndFlush(churchCaptor.capture());
        assertSame(parent, churchCaptor.getValue().getParentChurch());
        var auditCaptor = org.mockito.ArgumentCaptor.forClass(ChurchCreateAuditService.ChurchCreateAudit.class);
        verify(churchCreateAuditService).record(auditCaptor.capture());
        assertEquals("SUCCESS", auditCaptor.getValue().outcome());
        assertEquals(11L, auditCaptor.getValue().churchId());
    }
}
