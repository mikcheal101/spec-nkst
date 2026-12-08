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
import java.util.Collections;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * T199 - closes the residual dashboard aggregation branches: a null external counter
 * (timeout, not an authoritative zero), an available counter with a null value, and
 * restoring pre-existing request attributes when the pool reuses the caller thread.
 */
@ExtendWith(MockitoExtension.class)
class DashboardServiceImplBranchCoverageGapTest {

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

    @AfterEach
    void clearRequestAttributes() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void nullAnnouncementCountIsReportedAsTimeoutUnavailable() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.count()).thenReturn(4L);
        when(churchRepository.countByDeletedFalse()).thenReturn(2L);
        when(announcementClient.count()).thenReturn(null);

        DashboardResponse response = service.getCounters();

        assertThat(response.getAnnouncements()).isZero();
        assertThat(response.getAvailability().get("announcements").status())
                .isEqualTo(CounterAvailabilityStatus.UNAVAILABLE);
        assertThat(response.getAvailability().get("announcements").reason())
                .isEqualTo(CounterUnavailableReason.PROVIDER_TIMEOUT);
        assertThat(response.getMembers()).isEqualTo(4);
        assertThat(response.getChurches()).isEqualTo(2);
    }

    @Test
    void availableProviderCounterWithNullValueRendersZero() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.count()).thenReturn(1L);
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        when(announcementClient.count()).thenReturn(CounterAvailability.available(1));
        properties.getContributions().setEnabled(true);
        properties.getContributions().setUrl("http://contributions.test");
        DashboardAggregateProvider nullValued = new DashboardAggregateProvider() {
            @Override
            public String name() {
                return "contributions";
            }

            @Override
            public CounterAvailability count(Authentication authentication) {
                return new CounterAvailability(CounterAvailabilityStatus.AVAILABLE, null, null);
            }
        };
        when(providers.getIfAvailable(any())).thenReturn(List.of(nullValued));

        DashboardResponse response = service.getCounters();

        assertThat(response.getContributions()).isZero();
        assertThat(response.getAvailability().get("contributions").status())
                .isEqualTo(CounterAvailabilityStatus.AVAILABLE);
    }

    @Test
    void sameThreadPoolRestoresThePreviousRequestAttributes() {
        when(securityUtils.isSuperAdmin()).thenReturn(true);
        when(memberRepository.count()).thenReturn(1L);
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        when(announcementClient.count()).thenReturn(CounterAvailability.available(1));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer test-token");
        ServletRequestAttributes attributes = new ServletRequestAttributes(request);
        RequestContextHolder.setRequestAttributes(attributes);
        ExecutorService inline = new InlineExecutorService();
        DashboardServiceImpl inlineService = new DashboardServiceImpl(memberRepository, churchRepository,
                securityUtils, announcementClient, properties, providers, inline, 1000L);

        DashboardResponse response = inlineService.getCounters();

        assertThat(response.getAnnouncements()).isEqualTo(1);
        RequestAttributes restored = RequestContextHolder.getRequestAttributes();
        assertThat(restored).isSameAs(attributes);
    }

    /** Runs tasks on the caller thread so the worker already holds request attributes. */
    private static final class InlineExecutorService extends AbstractExecutorService {

        @Override
        public void execute(Runnable command) {
            command.run();
        }

        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return Collections.emptyList();
        }

        @Override
        public boolean isShutdown() {
            return false;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }
    }
}
