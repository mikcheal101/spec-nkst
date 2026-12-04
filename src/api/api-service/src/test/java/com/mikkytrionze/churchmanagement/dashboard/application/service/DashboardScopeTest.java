package com.mikkytrionze.churchmanagement.dashboard.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability;
import com.mikkytrionze.churchmanagement.dashboard.domain.provider.DashboardAggregateProvider;
import com.mikkytrionze.churchmanagement.dashboard.domain.provider.DashboardProviderProperties;
import com.mikkytrionze.churchmanagement.dashboard.infrastructure.AnnouncementClient;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class DashboardScopeTest {

    @Test
    void scopedDashboardUsesTheSameResolvedScopeAndIncludesTheAdministrator() {
        MemberRepository memberRepository = mock(MemberRepository.class);
        ChurchRepository churchRepository = mock(ChurchRepository.class);
        SecurityUtils securityUtils = mock(SecurityUtils.class);
        AnnouncementClient announcementClient = mock(AnnouncementClient.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<List<DashboardAggregateProvider>> providers = mock(ObjectProvider.class);
        Set<Long> scope = Set.of(1L, 2L, 3L);

        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(scope);
        when(memberRepository.countByChurchIdIn(scope)).thenReturn(42L);
        when(churchRepository.countByIdInAndDeletedFalse(scope)).thenReturn(3L);
        when(announcementClient.count()).thenReturn(CounterAvailability.available(0L));
        when(providers.getIfAvailable(any())).thenReturn(List.of());

        DashboardServiceImpl service = new DashboardServiceImpl(memberRepository, churchRepository,
                securityUtils, announcementClient, new DashboardProviderProperties(), providers);

        var response = service.getCounters();

        assertThat(response.getMembers()).isEqualTo(42);
        assertThat(response.getChurches()).isEqualTo(3);
        verify(memberRepository).countByChurchIdIn(scope);
        verify(memberRepository, never()).count();
        verify(churchRepository, never()).countByDeletedFalse();
    }

    @Test
    void superAdminDashboardKeepsTheGlobalCounts() {
        MemberRepository memberRepository = mock(MemberRepository.class);
        ChurchRepository churchRepository = mock(ChurchRepository.class);
        SecurityUtils securityUtils = mock(SecurityUtils.class);
        AnnouncementClient announcementClient = mock(AnnouncementClient.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<List<DashboardAggregateProvider>> providers = mock(ObjectProvider.class);

        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.count()).thenReturn(100L);
        when(churchRepository.countByDeletedFalse()).thenReturn(10L);
        when(announcementClient.count()).thenReturn(CounterAvailability.available(0L));
        when(providers.getIfAvailable(any())).thenReturn(List.of());

        DashboardServiceImpl service = new DashboardServiceImpl(memberRepository, churchRepository,
                securityUtils, announcementClient, new DashboardProviderProperties(), providers);

        var response = service.getCounters();

        assertThat(response.getMembers()).isEqualTo(100);
        assertThat(response.getChurches()).isEqualTo(10);
        verify(memberRepository, never()).countByChurchIdIn(any());
    }
}
