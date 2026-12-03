package com.mikkytrionze.auth.user.api.request;

/**
 * Caller-owned onboarding profile. All three properties are sent on every update.
 *
 * <p>An <strong>empty string</strong> is the explicit-clear sentinel: it removes that
 * required field and re-arms the gate, but only while the profile is complete. Non-empty
 * values are validated and canonicalized server-side. A {@code null} value is treated as a
 * missing field and rejected.</p>
 */
public record OnboardingProfileRequest(
        String fullName,
        String email,
        String phoneNumber
) {
}
