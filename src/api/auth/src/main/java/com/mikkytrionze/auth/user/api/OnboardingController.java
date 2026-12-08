package com.mikkytrionze.auth.user.api;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.user.api.request.OnboardingProfileRequest;
import com.mikkytrionze.auth.user.api.response.OnboardingStatusResponse;
import com.mikkytrionze.auth.user.application.service.OnboardingService;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Caller-scoped onboarding surface. There is no target identifier in the path or body, so a
 * caller can only read or update their own profile. Both routes stay reachable while gated;
 * every other administrative route is denied by {@code SecurityStateFilter}.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/auth/onboarding")
public class OnboardingController {

    private final UserRepository userRepository;
    private final OnboardingService onboardingService;

    @GetMapping("/status")
    public ResponseEntity<OnboardingStatusResponse> status(Authentication authentication) {
        return ResponseEntity.ok(onboardingService.status(currentUser(authentication)));
    }

    @PutMapping("/profile")
    public ResponseEntity<OnboardingStatusResponse> updateProfile(
            @RequestBody OnboardingProfileRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(onboardingService.updateProfile(currentUser(authentication), request));
    }

    /**
     * T098 (FR-015/T090 residual): both denials collapse to the single contract shape
     * {@code 401 UNAUTHENTICATED}. Rationale: per {@code contracts/auth-contract.md}
     * &sect;4.4 (A2) and {@code contracts/profile-contract.md} &sect;2.2, a missing
     * Authentication and a principal that resolves to no account are the same
     * surface — "session is missing, invalid, or expired". {@code INVALID_CREDENTIALS}
     * is reserved for "session valid but the presented credential is wrong"
     * (A2 wrong {@code currentPassword}; A1/A3 wrong password), so using it here
     * would keep two shapes for one unauthenticated surface and reintroduce an
     * account-existence signal. Fail-closed is preserved: both branches throw
     * before any service call, and the null-session branch returns before lookup.
     */
    private User currentUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required");
        }
        return userRepository.findByUsername(authentication.getName())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                        "UNAUTHENTICATED", "Authentication required"));
    }
}
