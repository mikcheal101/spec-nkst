package com.mikkytrionze.churchmanagement.shared.exception;

/**
 * Tier request validation failure. Renders status 400 with code
 * VALIDATION_ERROR. Used for missing reasons, unknown target tiers, and
 * other tier body violations the bean validator cannot express.
 */
public class TierValidationException extends RuntimeException {

    public static final String CODE = "VALIDATION_ERROR";

    public TierValidationException(String message) {
        super(message);
    }
}
