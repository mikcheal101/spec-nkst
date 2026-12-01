package com.mikkytrionze.churchmanagement.dashboard.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailabilityStatus;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterUnavailableReason;
import com.mikkytrionze.churchmanagement.dashboard.api.response.DashboardResponse;
import com.mikkytrionze.churchmanagement.dashboard.domain.provider.DashboardAggregateProvider;
import com.mikkytrionze.churchmanagement.dashboard.domain.provider.DashboardProviderProperties;
import com.mikkytrionze.churchmanagement.dashboard.infrastructure.AnnouncementClient;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** T076 - live counter semantics: real zeros, scoped counts, and explicit unavailability. */
@ExtendWith(MockitoExtension.class)
class DashboardServiceImplTest {

    @Mock private MemberRepository memberRepository;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private AnnouncementClient announcementClient;
    @Mock private ObjectProvider<List<DashboardAggregateProvider>> providers;

    private DashboardProviderProperties properties;
    private DashboardServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new DashboardProviderProperties();
        service = new DashboardServiceImpl(memberRepository, churchRepository, securityUtils,
                announcementClient, properties, providers);
    }

    @Test
    void superAdminGetsLiveCountsAndDisabledProvidersAreUnavailable() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.count()).thenReturn(10L);
        when(churchRepository.countByDeletedFalse()).thenReturn(3L);
        when(announcementClient.count()).thenReturn(CounterAvailability.available(7));

        DashboardResponse response = service.getCounters();

        assertThat(response.getMembers()).isEqualTo(10);
        assertThat(response.getChurches()).isEqualTo(3);
        assertThat(response.getAnnouncements()).isEqualTo(7);
        assertThat(response.getAvailability().get("members").status()).isEqualTo(CounterAvailabilityStatus.AVAILABLE);
        assertThat(response.getAvailability().get("contributions").reason())
                .isEqualTo(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
        assertThat(response.getAvailability().get("projects").reason())
                .isEqualTo(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
    }

    @Test
    void asyncAnnouncementCallRetainsTheRequestAuthorizationContext() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.count()).thenReturn(0L);
        when(churchRepository.countByDeletedFalse()).thenReturn(0L);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer test-token");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        when(announcementClient.count()).thenAnswer(invocation -> {
            assertThat(RequestContextHolder.getRequestAttributes()).isNotNull();
            return CounterAvailability.available(7);
        });

        try {
            DashboardResponse response = service.getCounters();
            assertThat(response.getAnnouncements()).isEqualTo(7);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void scopedPrincipalUsesScopedCounts() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of(1L, 2L));
        when(memberRepository.countByChurchIdIn(Set.of(1L, 2L))).thenReturn(4L);
        when(churchRepository.countByIdInAndDeletedFalse(Set.of(1L, 2L))).thenReturn(2L);
        when(announcementClient.count()).thenReturn(CounterAvailability.available(5));

        DashboardResponse response = service.getCounters();

        assertThat(response.getMembers()).isEqualTo(4);
        assertThat(response.getChurches()).isEqualTo(2);
        assertThat(response.getAvailability().get("churches").status())
                .isEqualTo(CounterAvailabilityStatus.AVAILABLE);
    }

    @Test
    void unavailableAnnouncementCounterIsNotRenderedAsAuthoritativeZero() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.count()).thenReturn(0L);
        when(churchRepository.countByDeletedFalse()).thenReturn(0L);
        when(announcementClient.count())
                .thenReturn(CounterAvailability.unavailable(CounterUnavailableReason.PROVIDER_TIMEOUT));

        DashboardResponse response = service.getCounters();

        assertThat(response.getAnnouncements()).isZero();
        assertThat(response.getAvailability().get("announcements").status())
                .isEqualTo(CounterAvailabilityStatus.UNAVAILABLE);
        assertThat(response.getAvailability().get("announcements").reason())
                .isEqualTo(CounterUnavailableReason.PROVIDER_TIMEOUT);
    }

    @Test
    void realZeroIsAvailableRatherThanUnavailable() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.count()).thenReturn(0L);
        when(churchRepository.countByDeletedFalse()).thenReturn(0L);
        when(announcementClient.count()).thenReturn(CounterAvailability.available(0));

        DashboardResponse response = service.getCounters();

        assertThat(response.getAvailability().get("members").status())
                .isEqualTo(CounterAvailabilityStatus.AVAILABLE);
        assertThat(response.getAvailability().get("members").value()).isZero();
    }
}
