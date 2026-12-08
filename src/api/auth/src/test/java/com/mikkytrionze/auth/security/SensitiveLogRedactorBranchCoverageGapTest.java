package com.mikkytrionze.auth.security;

import com.mikkytrionze.auth.common.application.service.SensitiveLogRedactor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Branch-gap cover for {@link SensitiveLogRedactor}: absent-value handling and the
 * truncated-hash correlation contract (HYG-US3-LEAK-006 through HYG-US3-LEAK-008).
 */
class SensitiveLogRedactorBranchCoverageGapTest {

    @Test
    void nullAndEmptyInputsReportAbsentWithoutHashing() {
        assertEquals("absent", SensitiveLogRedactor.truncatedHash(null));
        assertEquals("absent", SensitiveLogRedactor.truncatedHash(""));
    }

    @Test
    void truncatedHashIsDeterministicTwelveHexChars() {
        String first = SensitiveLogRedactor.truncatedHash("0240000001");
        String second = SensitiveLogRedactor.truncatedHash("0240000001");

        assertEquals(first, second, "equal inputs must correlate to equal hashes");
        assertEquals(12, first.length());
        assertTrue(first.matches("[0-9a-f]{12}"));
    }

    @Test
    void differentInputsProduceDifferentHashes() {
        assertNotEquals(SensitiveLogRedactor.truncatedHash("0240000001"),
                SensitiveLogRedactor.truncatedHash("0240000002"));
    }
}
