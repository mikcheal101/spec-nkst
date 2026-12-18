package com.mikkytrionze.announcement.application.service;

import com.mikkytrionze.announcement.api.request.CreateAnnouncementRequest;
import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
import com.mikkytrionze.announcement.domain.grpc.ChurchGrpcClient;
import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter;
import com.mikkytrionze.announcement.security.CommunicantAudienceGuard;
import com.mikkytrionze.announcement.security.MemberTierResolver;
import com.mikkytrionze.announcement.security.ScopeService;
import com.mikkytrionze.announcement.security.TierAudienceFilter;
import com.mikkytrionze.proto.church.GetChurchResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnnouncementServiceScopeTest {

    @Mock AnnouncementRepository repository;
    @Mock ChurchGrpcClient churchGrpcClient;
    @Mock ScopeService scopeService;
    AnnouncementServiceImpl service;

    @BeforeEach
    void setUp() {
        MemberTierResolver resolver = new MemberTierResolver();
        TierAudienceFilter filter = new TierAudienceFilter();
        CommunicantAudienceGuard guard = new CommunicantAudienceGuard(resolver, filter);
        service = new AnnouncementServiceImpl(repository, scopeService, churchGrpcClient,
                resolver, filter, guard, new AnnouncementIdempotencyGuard(repository),
                mock(AnnouncementAuditWriter.class));
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer tok");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }
    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); RequestContextHolder.resetRequestAttributes(); }

    private Announcement ann(long id, long churchId) {
        return Announcement.builder().id(id).churchId(churchId).churchName("C"+churchId).title("T"+id).content("c").priority(com.mikkytrionze.announcement.domain.model.Priority.LOW).rolesAllowed(List.of("ROLE_MEMBER")).expiresAt(LocalDateTime.now().plusDays(1)).deleted(false).build();
    }

    @Test
    void createAnnouncement_deniesOutOfScopeChurch() {
        var auth = new UsernamePasswordAuthenticationToken("u","n");
        SecurityContextHolder.getContext().setAuthentication(auth);
        when(churchGrpcClient.getChurchByToken("tok")).thenReturn(GetChurchResponse.newBuilder().setChurchId(2L).setChurchName("C2").build());
        when(scopeService.canAccessChurch(auth, 2L)).thenReturn(false);
        CreateAnnouncementRequest req = new CreateAnnouncementRequest(); req.setTitle("t"); req.setContent("c"); req.setPriority(com.mikkytrionze.announcement.domain.model.Priority.LOW); req.setRolesAllowed(List.of("ROLE_MEMBER")); req.setExpiresAt(LocalDateTime.now().plusDays(1));

        assertThrows(AccessDeniedException.class, () -> service.createAnnouncement(req, auth));
        verify(repository, never()).save(any());
    }

    @Test
    void fetchAnnouncements_filtersToScopedChurchesForNonSuperAdmin() {
        var auth = new UsernamePasswordAuthenticationToken("u", "n",
                List.of(new SimpleGrantedAuthority("TIER_GUEST"),
                        new SimpleGrantedAuthority("ROLE_MEMBER")));
        SecurityContextHolder.getContext().setAuthentication(auth);
        when(scopeService.isSuperAdmin(auth)).thenReturn(false);
        when(scopeService.scopedChurchIds(auth)).thenReturn(List.of(1L));
        Page<Announcement> page = new PageImpl<>(List.of(ann(1,1)), PageRequest.of(0,10), 1);
        when(repository.findVisible(eq(List.of(1L)), eq(false), eq(false), any(Pageable.class))).thenReturn(page);

        Page<AnnouncementResponse> result = service.fetchAnnouncements(PageRequest.of(0,10), auth);
        assertEquals(1, result.getContent().size());
        assertEquals(1L, result.getContent().get(0).getId());
    }

    @Test
    void findById_deniesOutOfScopeChurch() {
        var auth = new UsernamePasswordAuthenticationToken("u","n");
        SecurityContextHolder.getContext().setAuthentication(auth);
        when(repository.findById(9L)).thenReturn(Optional.of(ann(9,9L)));
        when(scopeService.canAccessChurch(auth, 9L)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.findById(9L, auth));
    }

    @Test
    void superAdminCanReadAllAnnouncements() {
        var auth = new UsernamePasswordAuthenticationToken("sa","n");
        SecurityContextHolder.getContext().setAuthentication(auth);
        when(scopeService.isSuperAdmin(auth)).thenReturn(true);
        Page<Announcement> page = new PageImpl<>(List.of(ann(1,1), ann(2,2)), PageRequest.of(0,10), 2);
        when(repository.findAll(any(Pageable.class))).thenReturn(page);

        Page<AnnouncementResponse> result = service.fetchAnnouncements(PageRequest.of(0,10), auth);
        assertEquals(2, result.getContent().size());
    }
}
