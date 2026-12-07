package com.mikkytrionze.auth.user.api.response;

import java.util.List;

/**
 * Additive security state returned by sign-in/refresh and mirrored into signed access-token
 * claims. Claim names and value domains are canonical (data-model.md §5).
 *
 * <p>T099 (019 residual) — {@code mustChangePassword} here is the canonical source; the
 * top-level {@code mustChangePassword} mirrors on {@code SignInResponse}/
 * {@code RefreshTokenResponse} are permanent additive copies of this field (kept for
 * pre-019/old clients, convenience only). The authoritative 019 gate signal is
 * {@code rotationRequired} plus the filter-level {@code 403 ROTATION_REQUIRED}.</p>
 */
public record SecurityState(
        boolean mustChangePassword,
        boolean onboardingRequired,
        List<String> onboardingMissing,
        String credentialState,
        long credentialEpoch
) {

    public static final int SECURITY_STATE_VERSION = 1;

    public static final String CLAIM_MUST_CHANGE_PASSWORD = "must_change_password";
    public static final String CLAIM_ONBOARDING_REQUIRED = "onboarding_required";
    public static final String CLAIM_ONBOARDING_MISSING = "onboarding_missing";
    public static final String CLAIM_CREDENTIAL_STATE = "cred_state";
    public static final String CLAIM_CREDENTIAL_EPOCH = "cred_epoch";
    public static final String CLAIM_SECURITY_STATE_VERSION = "sec_state_v";

    public static final String CREDENTIAL_STATE_TEMPORARY = "TEMPORARY";
    public static final String CREDENTIAL_STATE_ACTIVE = "ACTIVE";
    public static final String CREDENTIAL_STATE_EXPIRED = "EXPIRED";

    public static final String ONBOARDING_MISSING_PASSWORD = "PASSWORD";
    public static final String ONBOARDING_MISSING_PROFILE = "PROFILE";
}
