package com.mikkytrionze.churchmanagement.dashboard.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import org.springframework.security.core.Authentication;

/** T086 - provider configuration, delegation, and degraded aggregation branches. */
@ExtendWith(MockitoExtension.class)
class DashboardServiceImplProviderTest {

    @Mock private MemberRepository memberRepository;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private AnnouncementClient announcementClient;
    @Mock private ObjectProvider<List<DashboardAggregateProvider>> providers;

    private DashboardProviderProperties properties;

    @BeforeEach
    void setUp() {
        properties = new DashboardProviderProperties();
    }

    private DashboardServiceImpl service() {
        return new DashboardServiceImpl(memberRepository, churchRepository, securityUtils,
                announcementClient, properties, providers);
    }

    private DashboardAggregateProvider provider(String name, CounterAvailability value) {
        return new DashboardAggregateProvider() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public CounterAvailability count(Authentication authentication) {
                return value;
            }
        };
    }

    private void superAdmin() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.count()).thenReturn(1L);
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        when(announcementClient.count()).thenReturn(CounterAvailability.available(1));
    }

    @Test
    void enabledContributionProviderIsDelegated() {
        superAdmin();
        properties.getContributions().setEnabled(true);
        properties.getContributions().setUrl("http://contributions.test");
        when(providers.getIfAvailable(any()))
                .thenReturn(List.of(provider("contributions", CounterAvailability.available(12))));

        DashboardResponse response = service().getCounters();

        assertThat(response.getContributions()).isEqualTo(12);
        assertThat(response.getAvailability().get("contributions"))
                .isEqualTo(CounterAvailability.available(12));
    }

    @Test
    void enabledProviderWithoutAMatchingBeanIsUnavailable() {
        superAdmin();
        properties.getProjects().setEnabled(true);
        properties.getProjects().setUrl("http://projects.test");
        when(providers.getIfAvailable(any())).thenReturn(List.of());

        DashboardResponse response = service().getCounters();

        assertThat(response.getAvailability().get("projects").reason())
                .isEqualTo(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
    }

    @Test
    void providerErrorIsPropagatedAsErrorAvailability() {
        superAdmin();
        properties.getContributions().setEnabled(true);
        properties.getContributions().setUrl("http://contributions.test");
        when(providers.getIfAvailable(any())).thenReturn(List.of(
                provider("contributions", CounterAvailability.error(CounterUnavailableReason.PROVIDER_ERROR))));

        DashboardResponse response = service().getCounters();

        assertThat(response.getAvailability().get("contributions").status())
                .isEqualTo(CounterAvailabilityStatus.ERROR);
        assertThat(response.getAvailability().get("contributions").reason())
                .isEqualTo(CounterUnavailableReason.PROVIDER_ERROR);
    }

    @Test
    void configuredProviderWithBlankUrlIsUnavailable() {
        superAdmin();
        properties.getContributions().setEnabled(true);
        properties.getContributions().setUrl("  ");

        DashboardResponse response = service().getCounters();

        assertThat(response.getAvailability().get("contributions").reason())
                .isEqualTo(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
    }

    @Test
    void configuredProviderWithNullUrlIsUnavailable() {
        superAdmin();
        properties.getContributions().setEnabled(true);
        properties.getContributions().setUrl(null);

        DashboardResponse response = service().getCounters();

        assertThat(response.getAvailability().get("contributions").reason())
                .isEqualTo(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
    }

    @Test
    void scopedPrincipalWithoutChurchesReportsRealZero() {
        when(securityUtils.isSuperAdmin()).thenReturn(false);
        when(securityUtils.getScopedChurchIds()).thenReturn(Set.of());
        when(announcementClient.count()).thenReturn(CounterAvailability.available(0));

        DashboardResponse response = service().getCounters();

        assertThat(response.getMembers()).isZero();
        assertThat(response.getChurches()).isZero();
        assertThat(response.getAvailability().get("members")).isEqualTo(CounterAvailability.available(0));
        assertThat(response.getAvailability().get("churches")).isEqualTo(CounterAvailability.available(0));
    }

    @Test
    void aProviderThatNeverReturnsTriggersTheAggregateTimeout() {
        superAdmin();
        properties.getContributions().setEnabled(true);
        properties.getContributions().setUrl("http://contributions.test");
        when(providers.getIfAvailable(any())).thenReturn(List.of(new DashboardAggregateProvider() {
            @Override
            public String name() {
                return "contributions";
            }

            @Override
            public CounterAvailability count(Authentication authentication) {
                try {
                    Thread.sleep(1_200);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
                return CounterAvailability.available(1);
            }
        }));

        DashboardResponse response = service().getCounters();

        assertThat(response.getAvailability().get("members").status())
                .isEqualTo(CounterAvailabilityStatus.AVAILABLE);
        assertThat(response.getAvailability().get("announcements").reason())
                .isEqualTo(CounterUnavailableReason.PROVIDER_TIMEOUT);
        assertThat(response.getAvailability().get("contributions").reason())
                .isEqualTo(CounterUnavailableReason.PROVIDER_TIMEOUT);
        assertThat(response.getAvailability().get("projects").reason())
                .isEqualTo(CounterUnavailableReason.PROVIDER_TIMEOUT);
    }

    @Test
    void nullProviderResultIsReportedAsTimeout() {
        superAdmin();
        properties.getContributions().setEnabled(true);
        properties.getContributions().setUrl("http://contributions.test");
        when(providers.getIfAvailable(any())).thenReturn(List.of(provider("contributions", null)));

        DashboardResponse response = service().getCounters();

        assertThat(response.getAvailability().get("contributions").reason())
                .isEqualTo(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
    }
}
