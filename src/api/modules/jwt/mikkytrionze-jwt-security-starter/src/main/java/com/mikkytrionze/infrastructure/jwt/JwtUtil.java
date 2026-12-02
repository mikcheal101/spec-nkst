package com.mikkytrionze.infrastructure.jwt;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SecurityException;
import lombok.extern.slf4j.Slf4j;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

@Slf4j
public class JwtUtil {

    private final SecretKey secretKey;
    private final long expirationMs;
    private final long refreshExpirationMs;

    public JwtUtil(JwtProperties props) {
        this(props.getSecret(), props.getExpiration(), props.getRefreshExpiration());
    }

    public JwtUtil(String secret, long expirationMs, long refreshExpirationMs) {
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    // --- generation (subject/username-based) ---

    public String generateToken(String username) {
        return generateToken(username, expirationMs, "access", Map.of());
    }

    public String generateToken(String username, Map<String, Object> extraClaims) {
        return generateToken(username, expirationMs, "access", extraClaims);
    }

    public String generateToken(String username, String tokenType) {
        return generateToken(username, tokenType.equals("refresh") ? refreshExpirationMs : expirationMs, tokenType, Map.of());
    }

    public String generateToken(String username, long ttlMs, String tokenType) {
        return generateToken(username, ttlMs, tokenType, Map.of());
    }

    public String generateToken(String username, long ttlMs, String tokenType, Map<String, Object> extraClaims) {
        var builder = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(username)
                .claim("type", tokenType)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + ttlMs))
                .signWith(secretKey);
        extraClaims.forEach(builder::claim);
        return builder.compact();
    }

    // --- validation ---

    public boolean validate(String token) {
        return validateJwt(token);
    }

    public boolean validateJwt(String jwt) {
        if (jwt == null) return false;
        try {
            Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(jwt);
            return true;
        } catch (SecurityException e) {
            log.error("Invalid JWT signature: {}", e.getMessage());
        } catch (MalformedJwtException e) {
            log.error("Malformed JWT: {}", e.getMessage());
        } catch (ExpiredJwtException e) {
            log.error("Expired JWT: {}", e.getMessage());
        } catch (UnsupportedJwtException e) {
            log.error("Unsupported JWT: {}", e.getMessage());
        } catch (IllegalArgumentException e) {
            log.error("JWT claims string is empty: {}", e.getMessage());
        }
        return false;
    }

    // --- claim extraction ---

    public Claims getClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String getSubject(String token) {
        return getUsernameFromToken(token);
    }

    public String getUsernameFromToken(String token) {
        return getClaims(token).getSubject();
    }

    public String getTokenId(String token) {
        return getTokenIdFromToken(token);
    }

    public String getTokenIdFromToken(String token) {
        return getClaims(token).getId();
    }

    public <T> T getClaim(String token, String name, Class<T> type) {
        return getClaims(token).get(name, type);
    }

    public long getExpirationMs(String token) {
        return getExpirationFromToken(token);
    }

    public long getExpirationFromToken(String token) {
        return getClaims(token).getExpiration().getTime() - System.currentTimeMillis();
    }

    public Map<String, Object> getAllClaims(String token) {
        return getClaims(token);
    }
}
