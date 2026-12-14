package com.mikkytrionze.churchmanagement.member.application.validation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * T007 RED test first. Production class {@code MemberContactValidator}
 * lands in T022. This test must FAIL until T022 wires the validator.
 */
class MemberContactValidatorTest {

    @Test
    void shouldAcceptPlainDigits() {
        assertTrue(MemberContactValidator.isValidPhone("08030000000"));
    }

    @Test
    void shouldAcceptMinimumSevenDigits() {
        assertTrue(MemberContactValidator.isValidPhone("1234567"));
    }

    @Test
    void shouldAcceptMaximumFifteenDigits() {
        assertTrue(MemberContactValidator.isValidPhone("123456789012345"));
    }

    @Test
    void shouldAcceptLeadingPlus() {
        assertTrue(MemberContactValidator.isValidPhone("+2348030000000"));
    }

    @Test
    void shouldStripSeparatorsBeforeLengthCheck() {
        assertTrue(MemberContactValidator.isValidPhone("(080) 300-0000"));
        assertTrue(MemberContactValidator.isValidPhone("+234 (803) 000-0000"));
    }

    @Test
    void shouldRejectLetters() {
        assertFalse(MemberContactValidator.isValidPhone("0803ABC0000"));
    }

    @Test
    void shouldRejectBlankPhone() {
        assertFalse(MemberContactValidator.isValidPhone(null));
        assertFalse(MemberContactValidator.isValidPhone(""));
        assertFalse(MemberContactValidator.isValidPhone("   "));
    }

    @Test
    void shouldRejectTooShortPhone() {
        assertFalse(MemberContactValidator.isValidPhone("123456"));
    }

    @Test
    void shouldRejectTooLongPhone() {
        assertFalse(MemberContactValidator.isValidPhone("1234567890123456"));
    }

    @Test
    void shouldNormalizeBlankEmailToNull() {
        assertNull(MemberContactValidator.normalizeEmailToNull(null));
        assertNull(MemberContactValidator.normalizeEmailToNull(""));
        assertNull(MemberContactValidator.normalizeEmailToNull("   "));
    }

    @Test
    void shouldKeepNonBlankEmail() {
        assertEquals("user@example.com",
                MemberContactValidator.normalizeEmailToNull("user@example.com"));
    }

    @Test
    void shouldFlagBadEmail() {
        assertFalse(MemberContactValidator.isValidEmail(
                MemberContactValidator.normalizeEmailToNull("not-an-email")));
        assertFalse(MemberContactValidator.isValidEmail(
                MemberContactValidator.normalizeEmailToNull("user@")));
        assertFalse(MemberContactValidator.isValidEmail(
                MemberContactValidator.normalizeEmailToNull("@example.com")));
    }

    @Test
    void shouldAcceptBlankEmailAsValid() {
        assertTrue(MemberContactValidator.isValidEmail(
                MemberContactValidator.normalizeEmailToNull(null)));
        assertTrue(MemberContactValidator.isValidEmail(
                MemberContactValidator.normalizeEmailToNull("   ")));
    }

    @Test
    void shouldAcceptGoodEmail() {
        assertTrue(MemberContactValidator.isValidEmail("user@example.com"));
    }
}
