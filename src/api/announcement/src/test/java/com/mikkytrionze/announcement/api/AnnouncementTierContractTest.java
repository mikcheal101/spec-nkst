package com.mikkytrionze.announcement.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.application.service.AnnouncementIdempotencyGuard;
import com.mikkytrionze.announcement.application.service.AnnouncementServiceImpl;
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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * T015 - Guest sees only audience ALL in the assigned church.
 */
@ExtendWith(MockitoExtension.class)
class AnnouncementTierContractTest {

    @Mock
    private AnnouncementRepository repository;

    @Mock
    private ScopeService scopeService;

    @Mock
    private ChurchGrpcClient churchGrpcClient;

    private AnnouncementServiceImpl service;

    @BeforeEach
    void setUp() {
        MemberTierResolver resolver = new MemberTierResolver();
        TierAudienceFilter filter = new TierAudienceFilter();
        CommunicantAudienceGuard guard = new CommunicantAudienceGuard(resolver, filter);
        service = new AnnouncementServiceImpl(repository, scopeService, churchGrpcClient,
                resolver, filter, guard, new AnnouncementIdempotencyGuard(repository),
                mock(AnnouncementAuditWriter.class));
    }

    private Authentication guest() {
        return new UsernamePasswordAuthenticationToken("guest", "n",
                List.of(new SimpleGrantedAuthority("TIER_GUEST")));
    }

    private Announcement announcement(long id, long churchId, Audience audience, boolean eligible) {
        return Announcement.builder()
                .id(id)
                .churchId(churchId)
                .churchName("C" + churchId + "-" + id)
                .title("T" + id)
                .content("c")
                .priority(Priority.LOW)
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(audience)
                .eligibleStandard(eligible)
                .deleted(false)
                .build();
    }

    @Test
    void guestListQueriesOnlyAllInAssignedChurch() {
        Authentication auth = guest();
        var pageable = PageRequest.of(0, 10);
        when(scopeService.isSuperAdmin(auth)).thenReturn(false);
        when(scopeService.scopedChurchIds(auth)).thenReturn(List.of(1L));
        var page = new PageImpl<>(List.of(announcement(1, 1, Audience.ALL, false)));
        when(repository.findVisible(eq(List.of(1L)), eq(false), eq(false), any(Pageable.class)))
                .thenReturn(page);

        var result = service.fetchAnnouncements(pageable, auth);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getId()).isEqualTo(1L);
        ArgumentCaptor<Pageable> scan = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findVisible(eq(List.of(1L)), eq(false), eq(false), scan.capture());
        assertThat(scan.getValue().getPageNumber()).isZero();
        assertThat(scan.getValue().getPageSize()).isEqualTo(50);
    }

    @Test
    void guestCannotReadTargetedById() {
        Authentication auth = guest();
        when(repository.findById(2L))
                .thenReturn(Optional.of(announcement(2, 1, Audience.TARGETED, true)));
        when(scopeService.canAccessChurch(auth, 1L)).thenReturn(true);

        assertThatThrownBy(() -> service.findById(2L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void guestCannotReadOtherChurchById() {
        Authentication auth = guest();
        when(repository.findById(9L))
                .thenReturn(Optional.of(announcement(9, 2, Audience.ALL, false)));
        when(scopeService.canAccessChurch(auth, 2L)).thenReturn(false);

        assertThatThrownBy(() -> service.findById(9L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
        verify(repository, never()).save(any());
    }

    @Test
    void guestListIsEmptyWhenScopeIsEmpty() {
        Authentication auth = guest();
        var pageable = PageRequest.of(0, 10);
        when(scopeService.isSuperAdmin(auth)).thenReturn(false);
        when(scopeService.scopedChurchIds(auth)).thenReturn(List.of());

        var result = service.fetchAnnouncements(pageable, auth);

        assertThat(result.getContent()).isEmpty();
        verify(repository, never()).findVisible(any(), any(Boolean.class),
                any(Boolean.class), any());
        verify(repository, never()).findAll(any(PageRequest.class));
    }

    @Test
    void guestSeesAllAnnouncementById() {
        Authentication auth = new UsernamePasswordAuthenticationToken("guest", "n", List.of());
        when(repository.findById(1L))
                .thenReturn(Optional.of(announcement(1, 1, Audience.ALL, false)));
        when(scopeService.canAccessChurch(auth, 1L)).thenReturn(true);

        var response = service.findById(1L, auth);

        assertThat(response.getId()).isEqualTo(1L);
    }

    @Test
    void legacyRowWithoutAudienceReadsAsAll() {
        Authentication auth = new UsernamePasswordAuthenticationToken("guest", "n", List.of());
        Announcement legacy = announcement(8, 1, Audience.ALL, false);
        legacy.setAudience(null);
        when(repository.findById(8L)).thenReturn(Optional.of(legacy));
        when(scopeService.canAccessChurch(auth, 1L)).thenReturn(true);

        var response = service.findById(8L, auth);

        assertThat(response.getAudience()).isEqualTo("ALL");
    }

    @Test
    void guestListForChurch386ReturnsOnlyAllWithoutServerError() {
        Authentication auth = guest();
        var pageable = PageRequest.of(0, 10);
        when(scopeService.isSuperAdmin(auth)).thenReturn(false);
        when(scopeService.scopedChurchIds(auth)).thenReturn(List.of(386L));
        Announcement legacy = announcement(11, 386, Audience.ALL, false);
        legacy.setPriority(null);
        legacy.setAudience(null);
        when(repository.findVisible(eq(List.of(386L)), eq(false), eq(false), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(legacy)));

        var result = service.fetchAnnouncements(pageable, auth);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getAudience()).isEqualTo("ALL");
        assertThat(result.getContent().get(0).getPriority()).isEqualTo("LOW");
        assertThat(result.getContent().get(0).isEligibleStandard()).isFalse();
        verify(repository).findVisible(eq(List.of(386L)), eq(false), eq(false), any(Pageable.class));
    }

    @Test
    void guestListForChurch386ExcludesTargetedAndCommunicantRows() {
        Authentication auth = guest();
        var pageable = PageRequest.of(0, 10);
        when(scopeService.isSuperAdmin(auth)).thenReturn(false);
        when(scopeService.scopedChurchIds(auth)).thenReturn(List.of(386L));
        when(repository.findVisible(eq(List.of(386L)), eq(false), eq(false), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(announcement(12, 386, Audience.ALL, false))));

        var result = service.fetchAnnouncements(pageable, auth);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getAudience()).isEqualTo("ALL");
    }
}
