package com.mikkytrionze.auth.service;

import com.mikkytrionze.auth.user.application.service.CanonicalUsernameResolver;
import com.mikkytrionze.auth.user.application.service.PhoneNumberNormalizer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * T131. One canonical-username rule is shared by provisioning, relinking and sign-in.
 */
class CanonicalUsernameResolverTest {

    private final CanonicalUsernameResolver resolver =
            new CanonicalUsernameResolver(new PhoneNumberNormalizer());

    @Test
    void aNullIdentifierResolvesToAnEmptyCanonicalValue() {
        assertEquals("", resolver.resolve(null));
    }

    @Test
    void phoneNumbersUseTheFormattingOnlyNormalizer() {
        assertEquals("233241234567", resolver.resolve(" +233 24-123.4567 "));
        assertEquals("0240000001", resolver.resolve("024 000 0001"));
    }

    @Test
    void blankInputStaysBlank() {
        assertEquals("", resolver.resolve("   "));
    }

    @Test
    void nonPhoneIdentifiersFallBackToTrimmedLowerCase() {
        assertEquals("pastor.john@example.com", resolver.resolve("  Pastor.John@Example.COM "));
        assertEquals("legacy-user", resolver.resolve("Legacy-User"));
    }
}
