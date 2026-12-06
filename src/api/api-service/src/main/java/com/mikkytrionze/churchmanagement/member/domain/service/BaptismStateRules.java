package com.mikkytrionze.churchmanagement.member.domain.service;

import com.mikkytrionze.churchmanagement.member.api.request.BaptismRequest;
import com.mikkytrionze.churchmanagement.member.api.request.ValidationBounds;

import java.time.LocalDate;

/**
 * Explicit server-side rules for the baptised/non-baptised member state used by FR-022.
 *
 * <p>A baptised member MUST have a complete baptism record. A non-baptised member MUST NOT retain
 * one. These checks run before any mutation so a rejected transition leaves the aggregate
 * untouched.</p>
 */
public final class BaptismStateRules {

    private BaptismStateRules() {
    }

    public static boolean isTransition(boolean currentState, Boolean requestedState) {
        return currentState != isBaptised(requestedState);
    }

    public static void assertValidState(Boolean requestedState, BaptismRequest request) {
        if (!isBaptised(requestedState)) {
            return;
        }
        require(request.getSerialNumber() != null && request.getSerialNumber() >= ValidationBounds.SERIAL_NUMBER_MIN,
                "Baptised members require a positive serial number");
        require(request.getDateOfBaptism() != null && !request.getDateOfBaptism().isAfter(LocalDate.now()),
                "Baptised members require a baptism date that is not in the future");
        requireText(request.getWorshipCenter(), "worship center");
        requireText(request.getBibleVerse(), "bible verse");
        requireText(request.getBaptisedBy(), "baptised by");
    }

    public static boolean isBaptised(Boolean value) {
        return Boolean.TRUE.equals(value);
    }

    private static void requireText(String value, String field) {
        require(value != null && !value.isBlank(), "Baptised members require " + field);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
