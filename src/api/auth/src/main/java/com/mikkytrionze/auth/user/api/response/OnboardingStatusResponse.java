package com.mikkytrionze.auth.user.api.response;

import java.util.List;

/**
 * The caller's recomputed onboarding state plus the currently persisted profile values so an
 * interrupted onboarding can be resumed without a second read.
 */
public record OnboardingStatusResponse(
        boolean onboardingRequired,
        boolean passwordChangeRequired,
        boolean profileRequired,
        List<String> missing,
        String fullName,
        String email,
        String phoneNumber
) {
}
