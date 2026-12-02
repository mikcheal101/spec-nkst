package com.mikkytrionze.announcement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.domain.grpc.ChurchGrpcClient;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.security.ScopeService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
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

    @InjectMocks private AnnouncementServiceImpl service;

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
        when(announcementRepository.countByChurchIdIn(List.of(1L, 2L))).thenReturn(3L);

        assertThat(service.countVisible(authentication)).isEqualTo(3L);
    }

    @Test
    void emptyScopeCountsZero() {
        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of());

        assertThat(service.countVisible(authentication)).isZero();
    }
}
