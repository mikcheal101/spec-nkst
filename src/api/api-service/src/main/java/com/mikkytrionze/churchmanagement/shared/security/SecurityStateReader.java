package com.mikkytrionze.churchmanagement.shared.security;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Defensive reader for the canonical security-state access-token claims.
 *
 * <p>{@link Presence#ABSENT} means the token predates the claim schema.
 * {@link Presence#PRESENT} with a {@code null} state means the claims were present but
 * incomplete, malformed, or used an unsupported schema version. Callers must deny that case;
 * this reader never invents a permissive default.</p>
 */
@Component
public class SecurityStateReader {

    public static final String CLAIM_MUST_CHANGE_PASSWORD = "must_change_password";
    public static final String CLAIM_ONBOARDING_REQUIRED = "onboarding_required";
    public static final String CLAIM_ONBOARDING_MISSING = "onboarding_missing";
    public static final String CLAIM_CREDENTIAL_STATE = "cred_state";
    public static final String CLAIM_CREDENTIAL_EPOCH = "cred_epoch";
    public static final String CLAIM_SECURITY_STATE_VERSION = "sec_state_v";

    public static final int SECURITY_STATE_VERSION = 1;

    private static final Set<String> CREDENTIAL_STATES = Set.of("TEMPORARY", "ACTIVE", "EXPIRED");
    private static final Set<String> ONBOARDING_REQUIREMENTS = Set.of("PASSWORD", "PROFILE");
    private static final List<String> REQUIRED_CLAIMS = List.of(
            CLAIM_MUST_CHANGE_PASSWORD,
            CLAIM_ONBOARDING_REQUIRED,
            CLAIM_ONBOARDING_MISSING,
            CLAIM_CREDENTIAL_STATE,
            CLAIM_CREDENTIAL_EPOCH,
            CLAIM_SECURITY_STATE_VERSION);

    public enum Presence {
        ABSENT, PRESENT
    }

    public record SecurityState(
            boolean mustChangePassword,
            boolean onboardingRequired,
            List<String> onboardingMissing,
            String credentialState,
            long credentialEpoch
    ) {
    }

    public record ReadResult(Presence presence, SecurityState state) {

        public boolean isPresent() {
            return presence == Presence.PRESENT;
        }

        public boolean isValid() {
            return presence == Presence.PRESENT && state != null;
        }

        public boolean isAbsent() {
            return presence == Presence.ABSENT;
        }
    }

    public ReadResult read(Map<String, Object> claims) {
        if (claims == null || claims.keySet().stream().noneMatch(REQUIRED_CLAIMS::contains)) {
            return new ReadResult(Presence.ABSENT, null);
        }
        if (!claims.keySet().containsAll(REQUIRED_CLAIMS)) {
            return new ReadResult(Presence.PRESENT, null);
        }

        Boolean mustChange = asBoolean(claims.get(CLAIM_MUST_CHANGE_PASSWORD));
        Boolean onboardingRequired = asBoolean(claims.get(CLAIM_ONBOARDING_REQUIRED));
        List<String> missing = asStringList(claims.get(CLAIM_ONBOARDING_MISSING));
        String credentialState = asString(claims.get(CLAIM_CREDENTIAL_STATE));
        Long credentialEpoch = asLong(claims.get(CLAIM_CREDENTIAL_EPOCH));
        Long version = asLong(claims.get(CLAIM_SECURITY_STATE_VERSION));

        if (mustChange == null || onboardingRequired == null || missing == null
                || credentialState == null || credentialEpoch == null || version == null) {
            return new ReadResult(Presence.PRESENT, null);
        }
        if (version != SECURITY_STATE_VERSION) {
            return new ReadResult(Presence.PRESENT, null);
        }
        String normalizedState = credentialState.toUpperCase(Locale.ROOT);
        if (!CREDENTIAL_STATES.contains(normalizedState)) {
            return new ReadResult(Presence.PRESENT, null);
        }
        if (!ONBOARDING_REQUIREMENTS.containsAll(missing)) {
            return new ReadResult(Presence.PRESENT, null);
        }
        return new ReadResult(Presence.PRESENT, new SecurityState(
                mustChange, onboardingRequired, List.copyOf(missing), normalizedState, credentialEpoch));
    }

    private Boolean asBoolean(Object value) {
        return value instanceof Boolean bool ? bool : null;
    }

    private String asString(Object value) {
        return value instanceof String text && !text.isBlank() ? text : null;
    }

    private Long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }

    private List<String> asStringList(Object value) {
        if (!(value instanceof List<?> list)) {
            return null;
        }
        for (Object item : list) {
            if (!(item instanceof String text) || !ONBOARDING_REQUIREMENTS.contains(text)) {
                return null;
            }
        }
        return list.stream().map(item -> (String) item).toList();
    }
}
