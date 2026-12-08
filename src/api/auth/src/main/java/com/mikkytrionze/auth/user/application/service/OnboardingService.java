package com.mikkytrionze.auth.user.application.service;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.api.request.OnboardingProfileRequest;
import com.mikkytrionze.auth.user.api.response.OnboardingStatusResponse;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService.CredentialEvaluation;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Owns profile-derived onboarding completeness. Completeness is evaluated only for accounts
 * whose {@code profile_required} flag is set; members and other non-gated accounts can edit
 * their profile but never enter or re-arm the profile gate.
 *
 * <p>Every update sends all three properties. An empty string is the explicit-clear sentinel
 * and is accepted only while the profile is complete; clearing while already incomplete is
 * rejected with {@code PROFILE_CLEAR_NOT_ALLOWED} and performs no writes.</p>
 */
@Service
@RequiredArgsConstructor
public class OnboardingService {

    static final int MAX_FULL_NAME = 255;
    static final int MAX_EMAIL = 320;
    static final int MAX_PHONE = 32;
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final UserRepository userRepository;
    private final CredentialLifecycleService credentialLifecycleService;
    private final CredentialAuditService credentialAuditService;
    private final PhoneNumberNormalizer phoneNumberNormalizer;

    @Transactional(readOnly = true)
    public OnboardingStatusResponse status(User user) {
        CredentialEvaluation evaluation = credentialLifecycleService.evaluate(user, Instant.now());
        return toStatus(user, evaluation);
    }

    @Transactional
    public OnboardingStatusResponse updateProfile(User user, OnboardingProfileRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request body is required");
        }

        Map<String, String> errors = new LinkedHashMap<>();
        String fullName = normalize(request.fullName(), "fullName", errors,
                this::canonicalName, MAX_FULL_NAME);
        String email = normalize(request.email(), "email", errors,
                this::canonicalEmail, MAX_EMAIL);
        String phoneNumber = normalize(request.phoneNumber(), "phoneNumber", errors,
                this::canonicalPhone, MAX_PHONE);
        if (!errors.isEmpty()) {
            throw validationError(errors);
        }

        boolean explicitClear = isClear(request.fullName())
                || isClear(request.email())
                || isClear(request.phoneNumber());
        boolean wasProfileRequired = user.isProfileRequired();
        boolean wasIncomplete = wasProfileRequired && isIncomplete(user);

        if (explicitClear && wasIncomplete) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PROFILE_CLEAR_NOT_ALLOWED",
                    "A required profile field cannot be cleared while onboarding is incomplete");
        }

        if (email != null && user.getId() != null
                && userRepository.existsByEmailIgnoreCaseAndIdNot(email, user.getId())) {
            // T136 (FR-121): 409 exact signals carry the conflicting field in
            // details so mobile clients can highlight it without parsing text.
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS",
                    "The email address is not available",
                    Map.of("conflictingField", "email"));
        }
        if (phoneNumber != null && user.getId() != null
                && userRepository.existsByPhoneNumberAndIdNot(phoneNumber, user.getId())) {
            // T136 (FR-121): see above — phone twin of the email mapping.
            throw new ApiException(HttpStatus.CONFLICT, "PHONE_ALREADY_EXISTS",
                    "The phone number is not available",
                    Map.of("conflictingField", "phone"));
        }

        boolean wasComplete = !isIncomplete(user);
        Instant now = Instant.now();
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPhoneNumber(phoneNumber);

        boolean complete = !isIncomplete(user);
        if (complete) {
            if (user.getProfileCompletedAt() == null) {
                user.setProfileCompletedAt(now);
            }
            if (wasProfileRequired) {
                user.setProfileRequired(false);
                user.setCredentialStateVersion(user.getCredentialStateVersion() + 1);
                audit(user, CredentialAuditService.ONBOARDING_PROFILE_COMPLETED, "PROFILE_COMPLETE",
                        changedFields(request));
            }
        } else if (!wasProfileRequired && wasComplete && user.getProfileCompletedAt() != null) {
            // An explicit clear from a complete gated profile re-arms the gate. Non-gated
            // accounts never acquire the flag through a profile edit.
            user.setProfileRequired(true);
            user.setCredentialStateVersion(user.getCredentialStateVersion() + 1);
            audit(user, CredentialAuditService.ONBOARDING_PROFILE_INCOMPLETE, "PROFILE_INCOMPLETE",
                    clearedFields(request));
        }

        // T190 (019; Odin L3) — concurrent duplicates fail closed as 409. The
        // existsBy pre-checks above race with a concurrent commit: both
        // writers pass, one loses at flush time. A raw
        // DataIntegrityViolationException would surface as 500 and hide which
        // field clashed; instead re-probe the losing write and return the
        // same attributed 409 shape (code plus details.conflictingField) as
        // the pre-check path, so clients highlight the field identically.
        try {
            userRepository.save(user);
        } catch (org.springframework.dao.DataIntegrityViolationException concurrent) {
            throw toConcurrentConflict(email, phoneNumber, user.getId());
        }
        CredentialEvaluation evaluation = credentialLifecycleService.evaluate(user, Instant.now());
        return toStatus(user, evaluation);
    }

    /**
     * T190 (019; Odin L3) — attributes a concurrent unique violation to the
     * conflicting field by re-reading current committed state. Email is
     * probed before phone; when neither is taken (the winner rolled back, or
     * a non-contact constraint fired) the failure stays a 409 with the
     * generic {@code PROFILE_CONFLICT} code rather than leaking a 500.
     */
    private ApiException toConcurrentConflict(String email, String phoneNumber, Long userId) {
        if (email != null && userId != null
                && userRepository.existsByEmailIgnoreCaseAndIdNot(email, userId)) {
            return new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS",
                    "The email address is not available",
                    Map.of("conflictingField", "email"));
        }
        if (phoneNumber != null && userId != null
                && userRepository.existsByPhoneNumberAndIdNot(phoneNumber, userId)) {
            return new ApiException(HttpStatus.CONFLICT, "PHONE_ALREADY_EXISTS",
                    "The phone number is not available",
                    Map.of("conflictingField", "phone"));
        }
        return new ApiException(HttpStatus.CONFLICT, "PROFILE_CONFLICT",
                "The profile conflicts with an existing record");
    }

    private String normalize(String raw, String field, Map<String, String> errors,
                             Function<String, String> canonicalizer, int maxLength) {
        if (raw == null) {
            errors.put(field, "This field is required");
            return null;
        }
        if (raw.isEmpty()) {
            return null; // explicit-clear sentinel
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            errors.put(field, "This field must not be blank");
            return null;
        }
        if (trimmed.length() > maxLength) {
            errors.put(field, "This field must be at most " + maxLength + " characters");
            return null;
        }
        try {
            String canonical = canonicalizer.apply(trimmed);
            if (canonical == null || canonical.isBlank()) {
                errors.put(field, "This field is invalid");
                return null;
            }
            return canonical;
        } catch (IllegalArgumentException ex) {
            errors.put(field, ex.getMessage() == null ? "This field is invalid" : ex.getMessage());
            return null;
        }
    }

    private String canonicalName(String value) {
        return value.trim();
    }

    private String canonicalEmail(String value) {
        String canonical = value.trim().toLowerCase(Locale.ROOT);
        if (!EMAIL.matcher(canonical).matches()) {
            throw new IllegalArgumentException("Enter a valid email address");
        }
        return canonical;
    }

    private String canonicalPhone(String value) {
        String canonical = phoneNumberNormalizer.normalize(value);
        if (canonical.isBlank()) {
            throw new IllegalArgumentException("Enter a valid phone number");
        }
        return canonical;
    }

    private ApiException validationError(Map<String, String> errors) {
        List<Map<String, String>> fieldErrors = errors.entrySet().stream()
                .map(e -> Map.of("field", e.getKey(), "message", e.getValue()))
                .toList();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("fieldErrors", fieldErrors);
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "Request validation failed", details);
    }

    private OnboardingStatusResponse toStatus(User user, CredentialEvaluation evaluation) {
        return new OnboardingStatusResponse(
                evaluation.onboardingRequired(),
                evaluation.rotationRequired(),
                user.isProfileRequired(),
                evaluation.onboardingMissing(),
                user.getFullName(),
                user.getEmail(),
                user.getPhoneNumber());
    }

    private void audit(User user, String action, String reason, String metadataJson) {
        credentialAuditService.record(action, user.getId(), "SUCCESS", reason,
                user.getId(), user.getUsername(), metadataJson);
    }

    private String changedFields(OnboardingProfileRequest request) {
        List<String> fields = new ArrayList<>();
        if (!isClear(request.fullName())) fields.add("fullName");
        if (!isClear(request.email())) fields.add("email");
        if (!isClear(request.phoneNumber())) fields.add("phoneNumber");
        return metadata("set", fields);
    }

    private String clearedFields(OnboardingProfileRequest request) {
        List<String> fields = new ArrayList<>();
        if (isClear(request.fullName())) fields.add("fullName");
        if (isClear(request.email())) fields.add("email");
        if (isClear(request.phoneNumber())) fields.add("phoneNumber");
        return metadata("cleared", fields);
    }

    private String metadata(String key, List<String> fields) {
        return "{\"" + key + "\":[\"" + String.join("\",\"", fields) + "\"]}";
    }

    private boolean isClear(String value) {
        return value != null && value.isEmpty();
    }

    private boolean isIncomplete(User user) {
        return isBlank(user.getFullName()) || isBlank(user.getEmail()) || isBlank(user.getPhoneNumber());
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
