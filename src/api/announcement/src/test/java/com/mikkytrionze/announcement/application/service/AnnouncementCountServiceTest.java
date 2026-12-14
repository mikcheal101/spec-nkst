package com.mikkytrionze.announcement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.domain.grpc.ChurchGrpcClient;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter;
import com.mikkytrionze.announcement.security.CommunicantAudienceGuard;
import com.mikkytrionze.announcement.security.MemberTierResolver;
import com.mikkytrionze.announcement.security.ScopeService;
import com.mikkytrionze.announcement.security.TierAudienceFilter;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;

/** T078 - scoped, non-deleted announcement counting. */
@ExtendWith(MockitoExtension.class)
class AnnouncementCountServiceTest {

    @Mock private AnnouncementRepository announcementRepository;
    @Mock private ScopeService scopeService;
    @Mock private ChurchGrpcClient churchGrpcClient;
    @Mock private Authentication authentication;

    private AnnouncementServiceImpl service;

    @BeforeEach
    void setUp() {
        MemberTierResolver resolver = new MemberTierResolver();
        TierAudienceFilter filter = new TierAudienceFilter();
        CommunicantAudienceGuard guard = new CommunicantAudienceGuard(resolver, filter);
        service = new AnnouncementServiceImpl(announcementRepository, scopeService,
                churchGrpcClient, resolver, filter, guard, new AnnouncementIdempotencyGuard(announcementRepository),
                mock(AnnouncementAuditWriter.class));
    }

    @Test
    void superAdminCountsAllActiveAnnouncements() {
        when(scopeService.isSuperAdmin(authentication)).thenReturn(true);
        when(announcementRepository.countActive()).thenReturn(11L);

        assertThat(service.countVisible(authentication)).isEqualTo(11L);
    }

    @Test
    void scopedUserCountsOnlyTheirChurches() {
        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of(1L, 2L));
        when(authentication.isAuthenticated()).thenReturn(true);
        when(authentication.getAuthorities()).thenAnswer(invocation -> List.of());
        var page = new org.springframework.data.domain.PageImpl<>(
                java.util.List.of(open(1L, 1L), open(2L, 1L), open(3L, 2L)));
        when(announcementRepository.findVisible(
                org.mockito.ArgumentMatchers.eq(java.util.List.of(1L, 2L)),
                org.mockito.ArgumentMatchers.eq(false),
                org.mockito.ArgumentMatchers.eq(false),
                org.mockito.ArgumentMatchers.any())).thenReturn(page);

        assertThat(service.countVisible(authentication)).isEqualTo(3L);
    }

    private com.mikkytrionze.announcement.domain.model.Announcement open(Long id, Long churchId) {
        return com.mikkytrionze.announcement.domain.model.Announcement.builder()
                .id(id).churchId(churchId).churchName("C" + churchId).title("T" + id)
                .content("c").priority(com.mikkytrionze.announcement.domain.model.Priority.LOW)
                .expiresAt(java.time.LocalDateTime.now().plusDays(1)).deleted(false).build();
    }

    @Test
    void emptyScopeCountsZero() {
        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of());

        assertThat(service.countVisible(authentication)).isZero();
    }
}
