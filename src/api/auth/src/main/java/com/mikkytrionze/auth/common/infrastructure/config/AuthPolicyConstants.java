package com.mikkytrionze.auth.common.infrastructure.config;

/**
 * Single-definition defaults for auth security-policy values (HYG-US3-MAG-019,
 * HYG-US3-MAG-020, HYG-US3-MAG-021, HYG-US3-MAG-022, HYG-US3-MAG-023).
 * Every {@code @Value} expression below references one of these constants, so each
 * default is stated exactly once and stays in sync between the annotation default and
 * any code that reasons about the value. The property key remains the live override
 * path in every deployment.
 */
public final class AuthPolicyConstants {

    private AuthPolicyConstants() {
    }

    /** Step-up token lifetime in seconds (HYG-US3-MAG-019). Operator-tunable via configuration. */
    public static final int DEFAULT_STEP_UP_TTL_SECONDS = 300;

    /** Milliseconds in one second (HYG-US3-MAG-020). */
    public static final long MILLIS_PER_SECOND = 1000L;

    /** Seconds in one minute (HYG-US3-MAG-020). */
    public static final long SECONDS_PER_MINUTE = 60L;

    /** Default temporary-credential lifetime in days (HYG-US3-MAG-021). */
    public static final int DEFAULT_TEMPORARY_CREDENTIAL_TTL_DAYS = 30;

    /**
     * T179 (019; Odin M2) — member temporary-credential lifetime in days.
     * Provisioned members rotate within 7 days (R-02; 019 onboarding); the
     * legacy 30-day value above stays for pre-existing governance/backfill
     * paths that never opted into the 019 member window.
     */
    public static final int DEFAULT_MEMBER_TEMPORARY_CREDENTIAL_TTL_DAYS = 7;

    /**
     * T179 (019; Odin M2) — admin/governance temporary-credential lifetime in
     * days. Administrative reprovisioning of non-member (governance) accounts
     * keeps the 30-day window; only the member path uses the 7-day value.
     */
    public static final int DEFAULT_GOVERNANCE_TEMPORARY_CREDENTIAL_TTL_DAYS = 30;

    /** Default destination of the seed reconciliation report (HYG-US3-MAG-022). */
    public static final String DEFAULT_SEED_RECONCILIATION_REPORT_PATH =
            "specs/007-engr-003-backend-auth-super-admin-verification/artifacts/seed-reconciliation-report.json";

    /** Rate-limit defaults (HYG-US3-MAG-023). Enforcement thresholds are unchanged. */
    public static final String DEFAULT_RATE_LIMIT_STORE = "redis";
    public static final int DEFAULT_SIGNIN_MAX_ATTEMPTS = 5;
    public static final int DEFAULT_SIGNIN_WINDOW_MINUTES = 15;
    public static final int DEFAULT_REFRESH_MAX_REQUESTS = 30;
    public static final int DEFAULT_REFRESH_WINDOW_MINUTES = 15;
    public static final int DEFAULT_RESET_OTP_MAX_REQUESTS = 3;
    public static final int DEFAULT_RESET_OTP_WINDOW_MINUTES = 15;
    public static final int DEFAULT_STEPUP_GOVERNANCE_MAX_REQUESTS = 10;
    public static final int DEFAULT_STEPUP_GOVERNANCE_WINDOW_MINUTES = 15;
    public static final int DEFAULT_FIRST_LOGIN_MAX_ATTEMPTS = 5;
    public static final int DEFAULT_FIRST_LOGIN_WINDOW_MINUTES = 15;
    public static final int DEFAULT_CREDENTIAL_RESET_MAX_REQUESTS = 5;
    public static final int DEFAULT_CREDENTIAL_RESET_WINDOW_MINUTES = 15;

    /**
     * T104 (019): the common limiter fails CLOSED on Redis errors by default.
     * Set {@code auth.ratelimit.fail-open-enabled=true} only as a deliberate,
     * time-bound local/test override; production stays fail-closed per FR-012.
     *
     * <p>T128 (019; FR-012) — time-bound risk acceptance for the residual risk
     * below (T104 hardened the default in place; this record closes its "or risk
     * acceptance" arm):
     * <ul>
     *   <li>Scope: (a) the {@code auth.ratelimit.fail-open-enabled} override flag
     *   itself, and (b) the continued single-key ({@code check(key, max, window)})
     *   use of this common limiter on non-019 governance surfaces
     *   ({@code SystemConfigurationController}, {@code AuditLogController},
     *   {@code ProfileSecurityController}, {@code StepUpController},
     *   {@code UserGovernanceService#resetCredential}). The 019 member paths
     *   (A1/A2/A3/refresh) never use this limiter — they run through the
     *   fail-closed per-principal plus per-source member limiter, so 019
     *   behavior is unaffected by either residual.</li>
     *   <li>Owner: Hirekaan Micheal Hemen — sign-off GRANTED 2026-12-07; review 2027-03-07.</li>
     *   <li>Rationale: the override exists solely to keep local/test environments
     *   operable without Redis; non-019 governance surfaces keep single-key
     *   buckets because per-principal correlation there is a follow-up migration
     *   (see UserGovernanceService resetCredential path). Fail-closed remains
     *   the default and the only production posture.</li>
     *   <li>Expiry/review: 2027-03-07 (90 days). Re-confirm or complete the
     *   migration (per-key buckets or member-limiter adoption) by then; until
     *   the owner signs, production deployments keep the default
     *   {@code false}.</li>
     * </ul>
     */
    public static final boolean DEFAULT_RATE_LIMIT_FAIL_OPEN_ENABLED = false;
}
