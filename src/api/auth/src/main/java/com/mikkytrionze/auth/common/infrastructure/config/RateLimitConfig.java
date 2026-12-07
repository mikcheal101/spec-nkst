package com.mikkytrionze.auth.common.infrastructure.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import lombok.Getter;

@Getter
@lombok.Setter
@Configuration
public class RateLimitConfig {
    @Value("${auth.ratelimit.store:" + AuthPolicyConstants.DEFAULT_RATE_LIMIT_STORE + "}") private String store;
    @Value("${auth.ratelimit.signin.max-attempts:" + AuthPolicyConstants.DEFAULT_SIGNIN_MAX_ATTEMPTS + "}") private int signinMaxAttempts;
    @Value("${auth.ratelimit.signin.window-minutes:" + AuthPolicyConstants.DEFAULT_SIGNIN_WINDOW_MINUTES + "}") private int signinWindowMinutes;
    @Value("${auth.ratelimit.refresh.max-requests:" + AuthPolicyConstants.DEFAULT_REFRESH_MAX_REQUESTS + "}") private int refreshMaxRequests;
    @Value("${auth.ratelimit.refresh.window-minutes:" + AuthPolicyConstants.DEFAULT_REFRESH_WINDOW_MINUTES + "}") private int refreshWindowMinutes;
    @Value("${auth.ratelimit.reset-otp.max-requests:" + AuthPolicyConstants.DEFAULT_RESET_OTP_MAX_REQUESTS + "}") private int resetOtpMaxRequests;
    @Value("${auth.ratelimit.reset-otp.window-minutes:" + AuthPolicyConstants.DEFAULT_RESET_OTP_WINDOW_MINUTES + "}") private int resetOtpWindowMinutes;
    @Value("${auth.ratelimit.stepup-governance.max-requests:" + AuthPolicyConstants.DEFAULT_STEPUP_GOVERNANCE_MAX_REQUESTS + "}") private int stepupGovernanceMaxRequests;
    @Value("${auth.ratelimit.stepup-governance.window-minutes:" + AuthPolicyConstants.DEFAULT_STEPUP_GOVERNANCE_WINDOW_MINUTES + "}") private int stepupGovernanceWindowMinutes;
    @Value("${auth.ratelimit.first-login.max-attempts:" + AuthPolicyConstants.DEFAULT_FIRST_LOGIN_MAX_ATTEMPTS + "}") private int firstLoginMaxAttempts;
    @Value("${auth.ratelimit.first-login.window-minutes:" + AuthPolicyConstants.DEFAULT_FIRST_LOGIN_WINDOW_MINUTES + "}") private int firstLoginWindowMinutes;
    @Value("${auth.ratelimit.reset.max-requests:" + AuthPolicyConstants.DEFAULT_CREDENTIAL_RESET_MAX_REQUESTS + "}") private int credentialResetMaxRequests;
    @Value("${auth.ratelimit.reset.window-minutes:" + AuthPolicyConstants.DEFAULT_CREDENTIAL_RESET_WINDOW_MINUTES + "}") private int credentialResetWindowMinutes;
    @Value("${auth.ratelimit.fail-open-enabled:" + AuthPolicyConstants.DEFAULT_RATE_LIMIT_FAIL_OPEN_ENABLED + "}") private boolean failOpenEnabled;
}
