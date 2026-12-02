package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import org.junit.jupiter.api.Test;

/** T016 - breaker transitions without external dependencies. */
class SearchCircuitBreakerTest {

    @Test
    void closedBreakerAllowsRequests() {
        SearchCircuitBreaker breaker = new SearchCircuitBreaker(30_000);

        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.CLOSED);
        assertThat(breaker.allowRequest()).isTrue();
    }

    @Test
    void failureOpensTheBreakerAndBlocksUntilCooldownElapses() throws InterruptedException {
        SearchCircuitBreaker breaker = new SearchCircuitBreaker(40);
        breaker.recordFailure();

        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.OPEN);
        assertThat(breaker.allowRequest()).isFalse();
        assertThat(breaker.openedAt()).isPositive();

        Thread.sleep(60);

        assertThat(breaker.allowRequest()).isTrue();
        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.HALF_OPEN);
        assertThat(breaker.allowRequest()).as("only one half-open probe").isFalse();

        breaker.recordSuccess();
        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.CLOSED);
        assertThat(breaker.allowRequest()).isTrue();
    }

    @Test
    void failedProbeReopensTheBreaker() throws InterruptedException {
        SearchCircuitBreaker breaker = new SearchCircuitBreaker(10);
        breaker.recordFailure();
        Thread.sleep(20);

        assertThat(breaker.allowRequest()).isTrue();
        breaker.recordFailure();

        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.OPEN);
        assertThat(breaker.allowRequest()).isFalse();
    }

    @Test
    void configuredConstructorReadsTheFallbackOpenWindow() {
        SearchProperties properties = new SearchProperties();
        properties.getFallback().setCircuitOpenMs(1234);

        SearchCircuitBreaker breaker = new SearchCircuitBreaker(properties);

        assertThat(breaker.state()).isEqualTo(SearchCircuitBreaker.State.CLOSED);
    }
}
