package com.mikkytrionze.auth.user.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class SignInResponse {
    private String accessToken;
    private String refreshToken;
    private String tokenType;
    private long expiresIn;
    private long permissionsVersion;

    /** Additive credential/onboarding state; authoritative gate for every protected route. */
    private SecurityState securityState;
    /** Legacy-friendly mirror of {@code securityState.mustChangePassword}. */
    private Boolean mustChangePassword;

    // backward compatibility
    public String getToken() { return accessToken; }
    public void setToken(String token) { this.accessToken = token; }
}
