package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PhoneNumberNormalizerTest {

    private final PhoneNumberNormalizer normalizer = new PhoneNumberNormalizer();

    @Test
    void normalizesTheSharedVectors() {
        assertEquals("233241234567", normalizer.normalize(" +233 24-123.4567 "));
        assertEquals("0240000001", normalizer.normalize("(024) 000 0001"));
        assertEquals("0240000001", normalizer.normalize("024.000.0001"));
        assertEquals("0240000001", normalizer.normalize("+0240000001"));
    }

    @Test
    void treatsEmptyAndWhitespaceAsEmpty() {
        assertEquals("", normalizer.normalize(""));
        assertEquals("", normalizer.normalize("   "));
        assertEquals("", normalizer.normalize(null));
    }

    @Test
    void rejectsNonDigitInput() {
        assertThrows(IllegalArgumentException.class, () -> normalizer.normalize("abc123"));
        assertThrows(IllegalArgumentException.class, () -> normalizer.normalize("024-000-00AB"));
    }
}
