package com.mikkytrionze.churchmanagement.member.api.request;

/**
 * Single-definition validation bounds for member and profile requests (HYG-US3-MAG-013).
 * These bounds are observable contract facts; the validation suites pin identical
 * rejections. The telephone pattern requires 7–15 digits inside 7–20 total characters
 * of digits and formatting symbols.
 */
public final class ValidationBounds {

    private ValidationBounds() {}

    public static final int NAME_MAX = 100;

    public static final int EMAIL_MAX = 255;

    public static final String TEL_PATTERN = "^(?=.*(?:\\d.*){7,15})[+()\\-\\s\\d]{7,20}$";

    /** Baptism serial numbers are positive: the guard rejects values below this bound. */
    public static final int SERIAL_NUMBER_MIN = 1;
}
