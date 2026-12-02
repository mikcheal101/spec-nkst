package com.mikkytrionze.auth.user.api;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.RateLimitService;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.user.api.request.FirstLoginChangePasswordRequest;
import com.mikkytrionze.auth.user.api.response.SecurityState;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService;
import com.mikkytrionze.auth.user.application.service.PasswordPolicyService.PasswordIdentity;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * First-login rotation. All state and policy rules are owned by
 * {@link CredentialLifecycleService} and {@link PasswordPolicyService}; this controller only
 * orchestrates the call and maps stable error codes. No step-up is permitted because a gated
 * account cannot yet obtain one.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/auth/first-login")
public class FirstLoginController {

    private final UserRepository userRepository;
    private final CredentialLifecycleService credentialLifecycleService;
    private final PasswordPolicyService passwordPolicyService;
    private final PasswordEncoder passwordEncoder;
    private final RateLimitService rateLimitService;
    private final RateLimitConfig rateLimitConfig;

    @PostMapping("/change-password")
    public ResponseEntity<SecurityState> changePassword(
            @Valid @RequestBody FirstLoginChangePasswordRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        if (authentication == null || authentication.getName() == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", "Authentication required");
        }
        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "AUTH_ACCOUNT_NOT_ELIGIBLE", "Account is not eligible for authentication"));

        String source = httpRequest == null ? "unknown" : httpRequest.getRemoteAddr();
        rateLimitService.check("first-login:" + source + ":" + user.getUsername(),
                rateLimitConfig.getFirstLoginMaxAttempts(), rateLimitConfig.getFirstLoginWindowMinutes());

        credentialLifecycleService.assertCanAuthenticate(user, Instant.now());
        if (!user.isMustChangePassword()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AUTH_SECURITY_STATE_REQUIRED",
                    "The account is not required to rotate its credential");
        }
        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_CREDENTIALS",
                    "Current credential is invalid");
        }

        PasswordIdentity identity = new PasswordIdentity(user.getUsername(), user.getPhoneNumber(),
                user.getEmail(), user.getFullName());
        List<String> violations = passwordPolicyService.validate(request.newPassword(),
                request.confirmPassword(), request.currentPassword(), identity);
        if (!violations.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_POLICY_VIOLATION",
                    "The new password does not satisfy the password policy",
                    policyDetails(violations));
        }

        credentialLifecycleService.rotate(user, request.newPassword(), user.getId(), user.getUsername());
        CredentialLifecycleService.CredentialEvaluation evaluation =
                credentialLifecycleService.evaluate(user, Instant.now());
        return ResponseEntity.ok(new SecurityState(
                evaluation.rotationRequired(),
                evaluation.onboardingRequired(),
                evaluation.onboardingMissing(),
                evaluation.credentialState().name(),
                user.getCredentialStateVersion()));
    }

    private Map<String, Object> policyDetails(List<String> violations) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("violations", violations.stream()
                .map(code -> Map.of("code", code, "message", messageFor(code)))
                .toList());
        return details;
    }

    private String messageFor(String code) {
        return switch (code) {
            case "TOO_SHORT" -> "Use at least 12 characters";
            case "MISSING_UPPER" -> "Add an upper-case letter";
            case "MISSING_LOWER" -> "Add a lower-case letter";
            case "MISSING_NUMBER" -> "Add a number";
            case "MISSING_SYMBOL" -> "Add a symbol";
            case "COMMON_PASSWORD" -> "Choose a less common password";
            case "SAME_AS_CURRENT" -> "The new password must differ from the current one";
            case "CONTAINS_IDENTITY" -> "The password must not contain your identity details";
            case "MISMATCH" -> "The confirmation does not match";
            default -> "The password does not satisfy the policy";
        };
    }
}
