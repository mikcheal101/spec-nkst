package com.mikkytrionze.churchmanagement.search.infrastructure.fallback;

import com.mikkytrionze.churchmanagement.search.infrastructure.config.SearchProperties;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * T016 - minimal thread-safe circuit breaker guarding the Elasticsearch read path.
 *
 * <p>After a failure the breaker opens for {@code search.fallback.circuit-open-ms}. A single
 * half-open probe is allowed through when the cooldown elapses; success closes the breaker and
 * failure re-opens it.</p>
 */
@Component
public class SearchCircuitBreaker {

    /** Breaker state. */
    public enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicLong openedAt = new AtomicLong(0);
    private final AtomicLong probeInFlight = new AtomicLong(0);
    private final long openMs;

    @Autowired
    public SearchCircuitBreaker(SearchProperties properties) {
        this(properties.getFallback().getCircuitOpenMs());
    }

    public SearchCircuitBreaker(long openMs) {
        this.openMs = openMs;
    }

    public State state() {
        return state.get();
    }

    public boolean allowRequest() {
        State current = state.get();
        if (current == State.CLOSED) {
            return true;
        }
        if (current == State.HALF_OPEN) {
            return probeInFlight.compareAndSet(0, 1);
        }
        if (System.currentTimeMillis() - openedAt.get() >= openMs
                && state.compareAndSet(State.OPEN, State.HALF_OPEN)) {
            return probeInFlight.compareAndSet(0, 1);
        }
        return false;
    }

    public void recordSuccess() {
        probeInFlight.set(0);
        state.set(State.CLOSED);
    }

    public void recordFailure() {
        probeInFlight.set(0);
        openedAt.set(System.currentTimeMillis());
        state.set(State.OPEN);
    }

    long openedAt() {
        return openedAt.get();
    }
}
