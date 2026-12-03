package com.mikkytrionze.auth.user.api.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class RefreshTokenResponse {
    private String accessToken;
    private String refreshToken;
    private String tokenType;
    private long expiresIn;
    private long permissionsVersion;

    /** Re-derived from the database on every refresh; a refresh never clears a gate. */
    private SecurityState securityState;
    /** Legacy-friendly mirror of {@code securityState.mustChangePassword}. */
    private Boolean mustChangePassword;
}
