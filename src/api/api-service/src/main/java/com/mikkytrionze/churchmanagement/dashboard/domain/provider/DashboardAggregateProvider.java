package com.mikkytrionze.churchmanagement.dashboard.domain.provider;

import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability;
import org.springframework.security.core.Authentication;

/** Optional aggregate provider for contributions/projects counters. */
public interface DashboardAggregateProvider {

    String name();

    CounterAvailability count(Authentication authentication);
}
