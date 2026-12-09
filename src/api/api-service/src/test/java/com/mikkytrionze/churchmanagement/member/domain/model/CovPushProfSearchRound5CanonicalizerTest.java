package com.mikkytrionze.churchmanagement.member.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * T081 round-5: pins the reachable {@code MemberContactCanonicalizer} null and
 * blank-input branches (JaCoCo lines 32/33, 38/39, 56). The helpers are
 * package-visible, so this test lives in the same package.
 */
class CovPushProfSearchRound5CanonicalizerTest {

    @Test
    void nullPhoneCanonicalizesToNull() {
        assertNull(MemberContactCanonicalizer.canonicalizePhone(null));
    }

    @Test
    void formattingOnlyPhoneCanonicalizesToNull() {
        assertNull(MemberContactCanonicalizer.canonicalizePhone("  +-- ( ) "));
    }

    @Test
    void nonDigitPhoneCanonicalizesToNull() {
        assertNull(MemberContactCanonicalizer.canonicalizePhone("024-ABC-0001"));
    }

    @Test
    void nullEmailCanonicalizesToNull() {
        assertNull(MemberContactCanonicalizer.canonicalizeEmail(null));
    }

    @Test
    void blankEmailCanonicalizesToNull() {
        assertNull(MemberContactCanonicalizer.canonicalizeEmail("   "));
    }

    @Test
    void paddedMixedCaseEmailCanonicalizesToLowerTrimmed() {
        assertEquals("jane@test.com",
                MemberContactCanonicalizer.canonicalizeEmail("  Jane@TEST.com "));
    }
}
