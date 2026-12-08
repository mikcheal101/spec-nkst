package com.mikkytrionze.auth.user.api;

import com.mikkytrionze.auth.common.application.exception.ApiException;
import com.mikkytrionze.auth.common.application.service.AuditLogService;
import com.mikkytrionze.auth.common.application.service.RateLimitService;
import com.mikkytrionze.auth.common.infrastructure.config.AuthPolicyConstants;
import com.mikkytrionze.auth.common.infrastructure.config.RateLimitConfig;
import com.mikkytrionze.auth.common.infrastructure.redis.RedisKeyNamespaces;
import com.mikkytrionze.auth.user.api.request.StepUpRequest;
import com.mikkytrionze.auth.user.api.response.StepUpResponse;
import com.mikkytrionze.auth.user.domain.model.User;
import com.mikkytrionze.auth.user.domain.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Slf4j
public class StepUpController {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate redisTemplate;
    private final RateLimitService rateLimitService;
    private final RateLimitConfig rateLimitConfig;
    private final AuditLogService auditLogService;

    @Value("${auth.stepup.ttl-seconds:" + AuthPolicyConstants.DEFAULT_STEP_UP_TTL_SECONDS + "}")
    private long stepUpTtlSeconds = AuthPolicyConstants.DEFAULT_STEP_UP_TTL_SECONDS;

    @PostMapping("/step-up")
    public ResponseEntity<StepUpResponse> stepUp(@Valid @RequestBody StepUpRequest body, Authentication auth, HttpServletRequest req) {
        if (auth == null || auth.getName() == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", "Authentication required");
        }
        String username = auth.getName();
        // T124 (019; FR-015): non-disclosing. An unknown account shares the exact
        // 401 AUTH_STEP_UP_INVALID shape and "Invalid credentials" message as a
        // wrong password — the two cases stay indistinguishable on the wire.
        // (No authentication at all stays 401 AUTH_UNAUTHORIZED; that branch
        // carries no identity and cannot leak existence.)
        //
        // T138 trusted-surface acceptance (FR-015): step-up is reachable only
        // with a valid authenticated session, so the presenting username is
        // the token subject — not attacker-chosen input like A1/A3. An
        // unknown account here means token/user desync (deleted or renamed
        // account), not an enumeration oracle: an attacker cannot mint tokens
        // for arbitrary usernames without first signing in as them. The throw
        // therefore stays before rate-limit and audit (no row), while a
        // wrong password from a known authenticated actor records one DENIED
        // row with that actor for SC-007 accountability. Wire parity (T124)
        // is what the client pins; the audit asymmetry is admin-only and
        // accepted by owner sign-off GRANTED 2026-12-07 (Hirekaan Micheal Hemen, review 2027-03-07).
        User user = userRepository.findByUsername(username).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_STEP_UP_INVALID", "Invalid credentials"));
        String ip = req.getRemoteAddr();
        rateLimitService.check(RedisKeyNamespaces.STEP_UP_PREFIX + user.getId() + ":" + ip, rateLimitConfig.getStepupGovernanceMaxRequests(), rateLimitConfig.getStepupGovernanceWindowMinutes());
        String password = body.getPassword();
        if (password == null || !passwordEncoder.matches(password, user.getPassword())) {
            auditLogService.record("AUTH_STEP_UP", "USER", String.valueOf(user.getId()), "DENIED", "INVALID_PASSWORD", user.getId(), username, null, null, ip, req.getHeader("User-Agent"));
            throw new ApiException(HttpStatus.UNAUTHORIZED, "AUTH_STEP_UP_INVALID", "Invalid credentials");
        }
        String token = UUID.randomUUID().toString();
        long ttl = stepUpTtlSeconds;
        // T181 (019; Odin M4) — fail closed when the token-store write fails.
        // A step-up success response promises a usable token; swallowing the
        // store failure (previous `catch (Exception ignored)`) issued tokens
        // that verify against nothing while recording a SUCCESS audit row.
        // Now the write must succeed before any SUCCESS row or token leaves
        // this method: a store failure denies with 503, records one DENIED
        // row, and issues no token.
        try {
            redisTemplate.opsForValue().set(RedisKeyNamespaces.STEP_UP_PREFIX + token, String.valueOf(user.getId()), Duration.ofSeconds(ttl));
        } catch (Exception storeFailed) {
            log.warn("Step-up token store write failed, failing closed: {}", storeFailed.getMessage());
            auditLogService.record("AUTH_STEP_UP", "USER", String.valueOf(user.getId()), "DENIED", "STORE_UNAVAILABLE", user.getId(), username, null, null, ip, req.getHeader("User-Agent"));
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                    "Step-up is temporarily unavailable. Please try again.");
        }
        auditLogService.record("AUTH_STEP_UP", "USER", String.valueOf(user.getId()), "SUCCESS", null, user.getId(), username, null, null, ip, req.getHeader("User-Agent"));
        return ResponseEntity.ok(new StepUpResponse(token, ttl));
    }
}
