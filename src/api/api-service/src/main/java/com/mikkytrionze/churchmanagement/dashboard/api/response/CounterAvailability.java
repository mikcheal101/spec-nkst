package com.mikkytrionze.churchmanagement.dashboard.api.response;

import com.fasterxml.jackson.annotation.JsonIgnore;

/** Explicit availability for one dashboard counter. */
public record CounterAvailability(
        CounterAvailabilityStatus status,
        Long value,
        CounterUnavailableReason reason) {

    public static CounterAvailability available(long value) {
        return new CounterAvailability(CounterAvailabilityStatus.AVAILABLE, value, null);
    }

    public static CounterAvailability unavailable(CounterUnavailableReason reason) {
        return new CounterAvailability(CounterAvailabilityStatus.UNAVAILABLE, null, reason);
    }

    public static CounterAvailability error(CounterUnavailableReason reason) {
        return new CounterAvailability(CounterAvailabilityStatus.ERROR, null, reason);
    }

    @JsonIgnore
    public boolean isAvailable() {
        return status == CounterAvailabilityStatus.AVAILABLE;
    }
}
