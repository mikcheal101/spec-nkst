package com.mikkytrionze.churchmanagement.dashboard.application.service;

import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterUnavailableReason;
import com.mikkytrionze.churchmanagement.dashboard.api.response.DashboardResponse;
import com.mikkytrionze.churchmanagement.dashboard.domain.provider.DashboardAggregateProvider;
import com.mikkytrionze.churchmanagement.dashboard.domain.provider.DashboardProviderProperties;
import com.mikkytrionze.churchmanagement.dashboard.domain.service.DashboardService;
import com.mikkytrionze.churchmanagement.dashboard.infrastructure.AnnouncementClient;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/** T086 - live, scoped dashboard aggregation with explicit availability per counter. */
@Slf4j
@Service
public class DashboardServiceImpl implements DashboardService {

    private final MemberRepository memberRepository;
    private final ChurchRepository churchRepository;
    private final SecurityUtils securityUtils;
    private final AnnouncementClient announcementClient;
    private final DashboardProviderProperties providerProperties;
    private final ObjectProvider<List<DashboardAggregateProvider>> providers;
    private final ExecutorService dashboardExecutor;
    private final long countersTimeoutMs;

    @Autowired
    public DashboardServiceImpl(MemberRepository memberRepository,
                                ChurchRepository churchRepository,
                                SecurityUtils securityUtils,
                                AnnouncementClient announcementClient,
                                DashboardProviderProperties providerProperties,
                                ObjectProvider<List<DashboardAggregateProvider>> providers,
                                ExecutorService dashboardExecutor,
                                @Value("${dashboard.counters.timeout-ms:1000}") long countersTimeoutMs) {
        this.memberRepository = memberRepository;
        this.churchRepository = churchRepository;
        this.securityUtils = securityUtils;
        this.announcementClient = announcementClient;
        this.providerProperties = providerProperties;
        this.providers = providers;
        this.dashboardExecutor = dashboardExecutor;
        this.countersTimeoutMs = countersTimeoutMs;
    }

    /** Test-friendly constructor with an isolated daemon pool. */
    public DashboardServiceImpl(MemberRepository memberRepository,
                                ChurchRepository churchRepository,
                                SecurityUtils securityUtils,
                                AnnouncementClient announcementClient,
                                DashboardProviderProperties providerProperties,
                                ObjectProvider<List<DashboardAggregateProvider>> providers) {
        this(memberRepository, churchRepository, securityUtils, announcementClient, providerProperties,
                providers, daemonPool(), 1000L);
    }

    private static ExecutorService daemonPool() {
        AtomicInteger counter = new AtomicInteger();
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "dashboard-test-counter-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        return Executors.newFixedThreadPool(3, factory);
    }

    @Override
    public DashboardResponse getCounters() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean superAdmin = securityUtils.isSuperAdmin();
        Set<Long> scopedIds = superAdmin ? Set.of() : securityUtils.getScopedChurchIds();
        CounterAvailability members = superAdmin
                ? CounterAvailability.available(memberRepository.count())
                : CounterAvailability.available(scopedIds.isEmpty() ? 0 : memberRepository.countByChurchIdIn(scopedIds));
        CounterAvailability churches = superAdmin
                ? CounterAvailability.available(churchRepository.countByDeletedFalse())
                : CounterAvailability.available(scopedIds.isEmpty() ? 0 : churchRepository.countByIdInAndDeletedFalse(scopedIds));
        try {
            return liveResponse(authentication, members, churches);
        } catch (RuntimeException exception) {
            log.warn("Dashboard aggregation timed out; reporting unavailable external counters");
            return timeoutResponse(members, churches);
        }
    }

    private DashboardResponse liveResponse(Authentication authentication, CounterAvailability members,
                                           CounterAvailability churches) {
        RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
        CompletableFuture<CounterAvailability> announcements = CompletableFuture.supplyAsync(
                () -> withRequestAttributes(requestAttributes, announcementClient::count), dashboardExecutor);
        CompletableFuture<CounterAvailability> contributions = CompletableFuture.supplyAsync(
                () -> providerCount("contributions", authentication), dashboardExecutor);
        CompletableFuture<CounterAvailability> projects =
                CompletableFuture.supplyAsync(() -> providerCount("projects", authentication), dashboardExecutor);
        CompletableFuture.allOf(announcements, contributions, projects)
                .orTimeout(countersTimeoutMs, TimeUnit.MILLISECONDS)
                .join();
        Map<String, CounterAvailability> availability = new LinkedHashMap<>();
        availability.put("members", members);
        availability.put("churches", churches);
        availability.put("announcements", safeGet(announcements));
        availability.put("contributions", safeGet(contributions));
        availability.put("projects", safeGet(projects));
        return DashboardResponse.builder()
                .members(intValue(members))
                .churches(intValue(churches))
                .contributions(longValue(availability.get("contributions")))
                .projects(intValue(availability.get("projects")))
                .announcements(intValue(availability.get("announcements")))
                .availability(availability)
                .build();
    }

    private DashboardResponse timeoutResponse(CounterAvailability members, CounterAvailability churches) {
        Map<String, CounterAvailability> availability = new LinkedHashMap<>();
        availability.put("members", members);
        availability.put("churches", churches);
        for (String provider : List.of("announcements", "contributions", "projects")) {
            availability.put(provider, CounterAvailability.unavailable(CounterUnavailableReason.PROVIDER_TIMEOUT));
        }
        return DashboardResponse.builder()
                .members(intValue(members))
                .churches(intValue(churches))
                .availability(availability)
                .build();
    }
    private CounterAvailability withRequestAttributes(RequestAttributes attributes,
                                                      java.util.function.Supplier<CounterAvailability> action) {
        if (attributes == null) {
            return action.get();
        }
        RequestAttributes previous = RequestContextHolder.getRequestAttributes();
        RequestContextHolder.setRequestAttributes(attributes);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                RequestContextHolder.resetRequestAttributes();
            } else {
                RequestContextHolder.setRequestAttributes(previous);
            }
        }
    }

    private CounterAvailability providerCount(String name, Authentication authentication) {
        DashboardProviderProperties.Provider configuration = providerProperties.provider(name);
        if (!configuration.isEnabled() || configuration.getUrl() == null || configuration.getUrl().isBlank()) {
            return CounterAvailability.unavailable(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
        }
        List<DashboardAggregateProvider> available = providers.getIfAvailable(List::of);
        return available.stream()
                .filter(provider -> name.equalsIgnoreCase(provider.name()))
                .findFirst()
                .map(provider -> provider.count(authentication))
                .orElseGet(() -> CounterAvailability.unavailable(CounterUnavailableReason.NO_PROVIDER_CONFIGURED));
    }

    private CounterAvailability safeGet(CompletableFuture<CounterAvailability> future) {
        try {
            CounterAvailability value = future.getNow(null);
            return value == null
                    ? CounterAvailability.unavailable(CounterUnavailableReason.PROVIDER_TIMEOUT)
                    : value;
        } catch (RuntimeException exception) {
            return CounterAvailability.error(CounterUnavailableReason.PROVIDER_ERROR);
        }
    }

    private int intValue(CounterAvailability availability) {
        return availability.isAvailable() && availability.value() != null
                ? availability.value().intValue()
                : 0;
    }

    private long longValue(CounterAvailability availability) {
        return availability.isAvailable() && availability.value() != null
                ? availability.value()
                : 0L;
    }
}
