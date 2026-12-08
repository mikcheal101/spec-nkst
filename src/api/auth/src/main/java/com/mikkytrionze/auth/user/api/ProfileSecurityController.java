package com.mikkytrionze.auth.user.api;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.application.service.RateLimitService;
import com.mikkytrionze.auth.common.application.service.StepUpGuardService;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.user.api.request.ChangePasswordRequest;
import com.mikkytrionze.auth.user.application.service.CredentialLifecycleService;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/profile")
@RequiredArgsConstructor
public class ProfileSecurityController {
    // T099 (019 residual) — pre-019 admin surface (not part of the 019 A1/A2/A3 contract).
    // Denial codes are swept to the bare 019 contract codes: missing/unknown sessions use
    // 401 UNAUTHENTICATED (auth-contract §4.4) and a wrong current password uses 401
    // INVALID_CREDENTIALS (non-disclosing, same message as unknown accounts).
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CredentialLifecycleService credentialLifecycleService;
    private final AuditLogService auditLogService;
    private final RateLimitService rateLimitService;
    private final RateLimitConfig rateLimitConfig;
    private final StepUpGuardService stepUpGuardService;

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest req, Authentication auth, HttpServletRequest http) {
        if (auth == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required");
        User user = userRepository.findByUsername(auth.getName()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required"));
        String ip = http.getRemoteAddr();
        rateLimitService.check("pwd-change:" + user.getId() + ":" + ip, rateLimitConfig.getStepupGovernanceMaxRequests(), rateLimitConfig.getStepupGovernanceWindowMinutes());
        if (!passwordEncoder.matches(req.getCurrentPassword(), user.getPassword())) {
            auditLogService.record("PROFILE_PASSWORD_CHANGE", "USER", String.valueOf(user.getId()), "DENIED", "INVALID_CURRENT_PASSWORD", user.getId(), user.getUsername(), null, null, ip, http.getHeader("User-Agent"));
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        // step-up required for sensitive credential change
        stepUpGuardService.requireValidStepUp(req.getStepUpToken(), user.getId());
        credentialLifecycleService.changePassword(user, req.getCurrentPassword(),
                req.getNewPassword(), user.getId(), user.getUsername(), "PROFILE_CHANGE");
        auditLogService.record("PROFILE_PASSWORD_CHANGE", "USER", String.valueOf(user.getId()), "SUCCESS", null, user.getId(), user.getUsername(), null, null, ip, http.getHeader("User-Agent"));
        return ResponseEntity.noContent().build();
    }
}
