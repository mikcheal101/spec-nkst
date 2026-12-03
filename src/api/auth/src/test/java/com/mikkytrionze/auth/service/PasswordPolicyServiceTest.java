package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordPolicyServiceTest {

    private final PasswordPolicyService policy = new PasswordPolicyService();
    private final PasswordIdentity identity = new PasswordIdentity(
            "michael", "0240000001", "michael.owusu@example.com", "Michael Owusu");

    @Test
    void rejectsPasswordsShorterThanTwelveUnicodeCodePoints() {
        assertTrue(policy.validate("Abcdef1!xy", null, null, identity).contains("TOO_SHORT"));
        assertTrue(policy.validate("😀😀😀😀😀😀😀😀😀😀😀", null, null, identity).contains("TOO_SHORT"));
        assertFalse(policy.validate("Abcdef1!wxyz", null, null, identity).contains("TOO_SHORT"));
    }

    @Test
    void reportsEveryCompositionViolation() {
        List<String> missingUpper = policy.validate("abcdefghij1!", null, null, identity);
        assertTrue(missingUpper.contains("MISSING_UPPER"));

        List<String> missingLower = policy.validate("ABCDEFGHIJ1!", null, null, identity);
        assertTrue(missingLower.contains("MISSING_LOWER"));

        List<String> missingNumber = policy.validate("Abcdefghijk!", null, null, identity);
        assertTrue(missingNumber.contains("MISSING_NUMBER"));

        List<String> missingSymbol = policy.validate("Abcdefghij1", null, null, identity);
        assertTrue(missingSymbol.contains("MISSING_SYMBOL"));
    }

    @Test
    void rejectsCommonPasswordsCaseInsensitively() {
        assertTrue(policy.validate("password1234", null, null, identity).contains("COMMON_PASSWORD"));
        assertTrue(policy.validate("PASSWORD1234", null, null, identity).contains("COMMON_PASSWORD"));
    }

    @Test
    void rejectsReuseOfTheCurrentCredential() {
        String password = "Str0ng!Passw0rd";
        assertTrue(policy.validate(password, password, password, identity).contains("SAME_AS_CURRENT"));
    }

    @Test
    void rejectsIdentitySubstringsFromEveryIdentitySource() {
        assertTrue(policy.validate("Michael1!Secure", null, null, identity).contains("CONTAINS_IDENTITY"));
        assertTrue(policy.validate("X0240000001!aA", null, null, identity).contains("CONTAINS_IDENTITY"));
        assertTrue(policy.validate("A1!michael.owusu", null, null, identity).contains("CONTAINS_IDENTITY"));
        assertTrue(policy.validate("A1!OwusuSecure", null, null, identity).contains("CONTAINS_IDENTITY"));
    }

    @Test
    void rejectsConfirmationMismatch() {
        assertTrue(policy.validate("Str0ng!Passw0rd", "Different!Passw0rd", null, identity)
                .contains("MISMATCH"));
    }

    @Test
    void returnsMultipleViolationsTogetherInStableOrder() {
        List<String> violations = policy.validate("short", "different", "short", identity);

        assertTrue(violations.contains("TOO_SHORT"));
        assertTrue(violations.contains("MISSING_UPPER"));
        assertTrue(violations.contains("MISSING_NUMBER"));
        assertTrue(violations.contains("MISSING_SYMBOL"));
        assertTrue(violations.contains("SAME_AS_CURRENT"));
        assertTrue(violations.contains("MISMATCH"));
        assertEquals(List.of("TOO_SHORT", "MISSING_UPPER", "MISSING_NUMBER", "MISSING_SYMBOL",
                "SAME_AS_CURRENT", "MISMATCH"), violations);
    }

    @Test
    void acceptsACompliantNonIdentityPassword() {
        assertEquals(List.of(), policy.validate("Str0ng!Passw0rd", "Str0ng!Passw0rd", null, identity));
    }

    @Test
    void generatedTemporaryPasswordsAlwaysSatisfyThePolicyAndAvoidIdentity() {
        for (int i = 0; i < 250; i++) {
            String generated = policy.generateTemporaryPassword(identity);

            assertEquals(List.of(), policy.validate(generated, generated, null, identity),
                    "generated password must satisfy the policy: " + generated);
            assertFalse(generated.toLowerCase().contains("michael"));
            assertFalse(generated.contains("0240000001"));
            assertFalse(generated.toLowerCase().contains("owusu"));
            assertTrue(generated.codePointCount(0, generated.length()) >= 12);
        }
    }

    @Test
    void aNullCandidateIsTreatedAsEmptyAndReportsEveryCompositionViolation() {
        List<String> violations = policy.validate(null, null, null, identity);

        assertTrue(violations.contains("TOO_SHORT"));
        assertTrue(violations.contains("MISSING_UPPER"));
        assertTrue(violations.contains("MISSING_LOWER"));
        assertTrue(violations.contains("MISSING_NUMBER"));
        assertTrue(violations.contains("MISSING_SYMBOL"));
    }

    @Test
    void aNullIdentitySkipsTheIdentityRule() {
        assertEquals(List.of(), policy.validate("Str0ng!Passw0rd", "Str0ng!Passw0rd", "", null));
    }

    @Test
    void blankAndShortIdentityValuesAreIgnored() {
        PasswordIdentity minimal = new PasswordIdentity("ab", "   ", "", "");

        assertEquals(List.of(), policy.validate("Str0ng!Passw0rd", "Str0ng!Passw0rd", null, minimal));
    }

    @Test
    void anEmailWithoutAnAtSignContributesOnlyItsWholeValue() {
        PasswordIdentity noAt = new PasswordIdentity(null, null, "no-at-sign", null);

        assertEquals(List.of(), policy.validate("Str0ng!Passw0rd", "Str0ng!Passw0rd", null, noAt));
        assertTrue(policy.validate("A1!no-at-sign99", null, null, noAt).contains("CONTAINS_IDENTITY"));
    }
}
