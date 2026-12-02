package performance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailabilityStatus;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterUnavailableReason;
import com.mikkytrionze.churchmanagement.dashboard.api.response.DashboardResponse;
import com.mikkytrionze.churchmanagement.dashboard.application.service.DashboardServiceImpl;
import com.mikkytrionze.churchmanagement.dashboard.domain.provider.DashboardAggregateProvider;
import com.mikkytrionze.churchmanagement.dashboard.domain.provider.DashboardProviderProperties;
import com.mikkytrionze.churchmanagement.dashboard.infrastructure.AnnouncementClient;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;

/**
 * T094 - the dashboard must aggregate independent counters in parallel and stay inside the 1-second
 * SC-004/FR-015 budget while every counter's availability matches its authoritative source.
 */
@ExtendWith(MockitoExtension.class)
class DashboardPerformanceTest {

    private static final long BUDGET_MS = 1_000;

    @Mock private MemberRepository memberRepository;
    @Mock private ChurchRepository churchRepository;
    @Mock private SecurityUtils securityUtils;
    @Mock private AnnouncementClient announcementClient;

    private DashboardProviderProperties properties;

    @BeforeEach
    void setUp() {
        properties = new DashboardProviderProperties();
        when(securityUtils.isSuperAdmin()).thenReturn(true);
    }

    @Test
    void parallelProvidersCompleteInsideTheOneSecondBudgetWithMatchingAvailability() {
        when(memberRepository.count()).thenReturn(12L);
        when(churchRepository.countByDeletedFalse()).thenReturn(3L);
        when(announcementClient.count()).thenAnswer(invocation -> {
            sleep(40);
            return CounterAvailability.available(9);
        });

        properties.getContributions().setEnabled(true);
        properties.getContributions().setUrl("http://contributions.test/count");
        DashboardAggregateProvider contributions = provider("contributions", 180, CounterAvailability.available(44));

        long started = System.nanoTime();
        DashboardResponse response = service(contributions).getCounters();
        long elapsedMs = (System.nanoTime() - started) / 1_000_000;

        assertThat(elapsedMs).isLessThan(BUDGET_MS);
        assertThat(response.getMembers()).isEqualTo(12);
        assertThat(response.getChurches()).isEqualTo(3);
        assertThat(response.getAnnouncements()).isEqualTo(9);
        assertThat(response.getContributions()).isEqualTo(44);
        assertThat(response.getAvailability().get("members"))
                .isEqualTo(CounterAvailability.available(12));
        assertThat(response.getAvailability().get("churches"))
                .isEqualTo(CounterAvailability.available(3));
        assertThat(response.getAvailability().get("announcements"))
                .isEqualTo(CounterAvailability.available(9));
        assertThat(response.getAvailability().get("contributions"))
                .isEqualTo(CounterAvailability.available(44));
        assertThat(response.getAvailability().get("projects").status())
                .isEqualTo(CounterAvailabilityStatus.UNAVAILABLE);
        assertThat(response.getAvailability().get("projects").reason())
                .isEqualTo(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
    }

    @Test
    void oneSlowProviderSurfacesProviderTimeoutWithoutPushingPastTheBudget() {
        when(memberRepository.count()).thenReturn(1L);
        when(churchRepository.countByDeletedFalse()).thenReturn(1L);
        when(announcementClient.count()).thenAnswer(invocation -> {
            sleep(30);
            return CounterAvailability.available(2);
        });

        properties.getContributions().setEnabled(true);
        properties.getContributions().setUrl("http://contributions.test/count");
        DashboardAggregateProvider slow = provider("contributions", 240,
                CounterAvailability.unavailable(CounterUnavailableReason.PROVIDER_TIMEOUT));

        long started = System.nanoTime();
        DashboardResponse response = service(slow).getCounters();
        long elapsedMs = (System.nanoTime() - started) / 1_000_000;

        assertThat(elapsedMs).isLessThan(BUDGET_MS);
        assertThat(response.getAvailability().get("announcements"))
                .isEqualTo(CounterAvailability.available(2));
        assertThat(response.getAvailability().get("contributions").status())
                .isEqualTo(CounterAvailabilityStatus.UNAVAILABLE);
        assertThat(response.getAvailability().get("contributions").reason())
                .isEqualTo(CounterUnavailableReason.PROVIDER_TIMEOUT);
        // The unavailable provider is never rendered as an authoritative zero.
        assertThat(response.getContributions()).isZero();
    }

    private DashboardServiceImpl service(DashboardAggregateProvider contributions) {
        @SuppressWarnings("unchecked")
        ObjectProvider<List<DashboardAggregateProvider>> providers =
                org.mockito.Mockito.mock(ObjectProvider.class);
        when(providers.getIfAvailable(org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(contributions));
        return new DashboardServiceImpl(memberRepository, churchRepository, securityUtils,
                announcementClient, properties, providers);
    }

    private DashboardAggregateProvider provider(String name, long delayMs, CounterAvailability value) {
        AtomicLong calls = new AtomicLong();
        return new DashboardAggregateProvider() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public CounterAvailability count(Authentication authentication) {
                calls.incrementAndGet();
                sleep(delayMs);
                return value;
            }
        };
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
