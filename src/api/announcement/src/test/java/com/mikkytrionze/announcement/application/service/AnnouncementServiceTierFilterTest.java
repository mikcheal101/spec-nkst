package com.mikkytrionze.announcement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.domain.grpc.ChurchGrpcClient;
import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.domain.model.Priority;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter;
import com.mikkytrionze.announcement.security.CommunicantAudienceGuard;
import com.mikkytrionze.announcement.security.MemberTierResolver;
import com.mikkytrionze.announcement.security.ScopeService;
import com.mikkytrionze.announcement.security.TierAudienceFilter;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * T018 - scope-plus-audience filter runs in the database query before
 * pagination; the service never filters pages in memory.
 */
class AnnouncementServiceTierFilterTest {

    private AnnouncementRepository repository;
    private ScopeService scopeService;
    private ChurchGrpcClient churchGrpcClient;
    private AnnouncementServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(AnnouncementRepository.class);
        scopeService = mock(ScopeService.class);
        churchGrpcClient = mock(ChurchGrpcClient.class);
        MemberTierResolver resolver = new MemberTierResolver();
        TierAudienceFilter filter = new TierAudienceFilter();
        CommunicantAudienceGuard guard = new CommunicantAudienceGuard(resolver, filter);
        service = new AnnouncementServiceImpl(repository, scopeService, churchGrpcClient,
                resolver, filter, guard, new AnnouncementIdempotencyGuard(repository),
                mock(AnnouncementAuditWriter.class));
    }

    private Authentication auth(String... authorities) {
        return new UsernamePasswordAuthenticationToken("user", "n",
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList());
    }

    private Announcement announcement(long id, long churchId) {
        return Announcement.builder()
                .id(id)
                .churchId(churchId)
                .churchName("C" + churchId + "-" + id)
                .title("title-" + id)
                .content("content")
                .priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.of(2026, 12, 31, 10, 0))
                .audience(Audience.ALL)
                .eligibleStandard(false)
                .build();
    }

    private Announcement open(long id, long churchId) {
        return Announcement.builder()
                .id(id)
                .churchId(churchId)
                .churchName("C" + churchId + "-" + id)
                .title("title-" + id)
                .content("content")
                .priority(Priority.LOW)
                .expiresAt(LocalDateTime.of(2026, 12, 31, 10, 0))
                .audience(Audience.ALL)
                .eligibleStandard(false)
                .build();
    }

    @Test
    void fetchDelegatesScopeAndAudienceToTheDatabaseQuery() {
        Authentication authentication = auth("TIER_STANDARD_MEMBER", "ROLE_MEMBER");
        var pageable = PageRequest.of(0, 20);
        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of(1L));
        when(repository.findVisible(eq(List.of(1L)), eq(true), eq(false), eq(Pageable.unpaged())))
                .thenReturn(new PageImpl<>(List.of(announcement(1L, 1L))));

        var page = service.fetchAnnouncements(pageable, authentication);

        assertThat(page.getContent()).hasSize(1);
        verify(repository).findVisible(eq(List.of(1L)), eq(true), eq(false), eq(Pageable.unpaged()));
        verify(repository, never()).findAll(any(PageRequest.class));
    }

    @Test
    void revokedMemberGetsEmptyPageWithoutQuery() {
        Authentication authentication = auth("TIER_VERIFIED_COMMUNICANT", "REVOKED");
        var pageable = PageRequest.of(0, 20);
        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of(1L));

        var page = service.fetchAnnouncements(pageable, authentication);

        assertThat(page.getContent()).isEmpty();
        verify(repository, never()).findVisible(any(), any(Boolean.class),
                any(Boolean.class), any());
        verify(repository, never()).findAll(any(PageRequest.class));
    }

    @Test
    void countVisibleIsTierAware() {
        Authentication authentication = auth("TIER_GUEST");
        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of(1L));
        when(repository.findVisible(eq(List.of(1L)), eq(false), eq(false), any()))
                .thenReturn(new PageImpl<>(List.of(
                        open(1L, 1L), open(2L, 1L), open(3L, 1L), open(4L, 1L))));

        assertThat(service.countVisible(authentication)).isEqualTo(4L);
        verify(repository, never()).countByChurchIdIn(any());
    }

    @Test
    void revokedMemberCountIsZeroWithoutQuery() {
        Authentication authentication = auth("TIER_GUEST", "REVOKED");
        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of(1L));

        assertThat(service.countVisible(authentication)).isZero();
        verify(repository, never()).findVisible(any(), any(Boolean.class), any(Boolean.class), any());
    }
}
