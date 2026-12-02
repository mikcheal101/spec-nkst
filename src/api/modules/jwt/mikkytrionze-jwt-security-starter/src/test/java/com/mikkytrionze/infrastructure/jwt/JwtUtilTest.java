package com.mikkytrionze.infrastructure.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JwtUtilTest {

    private static final String SECRET = "thisIsMyTestSecretKeyForJwtUnitTestingPurposesOnly1234567890";
    private static final long EXPIRATION = 3600000L;
    private static final long REFRESH_EXPIRATION = 86400000L;

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil(SECRET, EXPIRATION, REFRESH_EXPIRATION);
    }

    // --- constructors ---

    @Test
    void constructorWithProperties() {
        JwtProperties props = new JwtProperties();
        props.setSecret(SECRET);
        props.setExpiration(EXPIRATION);
        props.setRefreshExpiration(REFRESH_EXPIRATION);

        JwtUtil fromProps = new JwtUtil(props);
        String token = fromProps.generateToken("user");
        assertNotNull(token);
        assertTrue(fromProps.validateJwt(token));
    }

    // --- generateToken(String) ---

    @Test
    void generateToken_withUsername_returnsValidToken() {
        String token = jwtUtil.generateToken("test-user");
        assertNotNull(token);
        assertFalse(token.isBlank());
        assertTrue(jwtUtil.validateJwt(token));
    }

    // --- generateToken(String, Map) ---

    @Test
    void generateToken_withExtraClaims_includesThem() {
        String token = jwtUtil.generateToken("user", Map.of("role", "admin", "dept", "finance"));
        Claims claims = jwtUtil.getClaims(token);
        assertEquals("admin", claims.get("role"));
        assertEquals("finance", claims.get("dept"));
        assertEquals("access", claims.get("type"));
    }

    // --- generateToken(String, String) ---

    @Test
    void generateToken_withTokenTypeRefresh_usesRefreshExpiration() {
        String token = jwtUtil.generateToken("user", "refresh");
        Claims claims = jwtUtil.getClaims(token);
        assertEquals("refresh", claims.get("type"));
        long ttl = claims.getExpiration().getTime() - System.currentTimeMillis();
        assertTrue(ttl > EXPIRATION);
    }

    @Test
    void generateToken_withTokenTypeAccess_usesAccessExpiration() {
        String token = jwtUtil.generateToken("user", "access");
        Claims claims = jwtUtil.getClaims(token);
        assertEquals("access", claims.get("type"));
    }

    // --- generateToken(String, long, String) ---

    @Test
    void generateToken_withCustomTtlAndType() {
        String token = jwtUtil.generateToken("user", 5000L, "custom");
        Claims claims = jwtUtil.getClaims(token);
        assertEquals("custom", claims.get("type"));
        assertEquals("user", claims.getSubject());
    }

    // --- generateToken(String, long, String, Map) ---

    @Test
    void generateToken_withAllParams() {
        String token = jwtUtil.generateToken("user", 10000L, "test", Map.of("key1", "val1", "key2", 42));
        Claims claims = jwtUtil.getClaims(token);
        assertEquals("user", claims.getSubject());
        assertEquals("test", claims.get("type"));
        assertEquals("val1", claims.get("key1"));
        assertEquals(42, claims.get("key2", Integer.class));
    }

    @Test
    void generateToken_eachCallHasUniqueJti() {
        String token1 = jwtUtil.generateToken("user");
        String token2 = jwtUtil.generateToken("user");
        assertNotEquals(jwtUtil.getTokenIdFromToken(token1), jwtUtil.getTokenIdFromToken(token2));
    }

    // --- validate / validateJwt ---

    @Test
    void validateJwt_withValidToken_returnsTrue() {
        String token = jwtUtil.generateToken("test-user");
        assertTrue(jwtUtil.validateJwt(token));
    }

    @Test
    void validate_withValidToken_returnsTrue() {
        String token = jwtUtil.generateToken("test-user");
        assertTrue(jwtUtil.validate(token));
    }

    @Test
    void validateJwt_withInvalidSignature_returnsFalse() {
        SecretKey differentKey = Keys.hmacShaKeyFor(
                "aDifferentSecretKeyThatIsLongEnoughForHmacSha256!!".getBytes(StandardCharsets.UTF_8));
        String token = Jwts.builder()
                .subject("test-user")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + EXPIRATION))
                .signWith(differentKey)
                .compact();
        assertFalse(jwtUtil.validateJwt(token));
    }

    @Test
    void validateJwt_withMalformedToken_returnsFalse() {
        assertFalse(jwtUtil.validateJwt("malformed-jwt-token"));
    }

    @Test
    void validateJwt_withExpiredToken_returnsFalse() {
        JwtUtil shortLived = new JwtUtil(SECRET, -1000L, REFRESH_EXPIRATION);
        String token = shortLived.generateToken("user");
        assertFalse(shortLived.validateJwt(token));
    }

    @Test
    void validateJwt_withUnsignedToken_returnsFalse() {
        String unsignedJwt = Jwts.builder()
                .subject("test-user")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + EXPIRATION))
                .compact();
        assertFalse(jwtUtil.validateJwt(unsignedJwt));
    }

    @Test
    void validateJwt_withEmptyToken_returnsFalse() {
        assertFalse(jwtUtil.validateJwt(""));
    }

    @Test
    void validateJwt_withNullToken_returnsFalse() {
        assertFalse(jwtUtil.validateJwt(null));
    }

    // --- getSubject / getUsernameFromToken ---

    @Test
    void getSubject_returnsUsername() {
        String token = jwtUtil.generateToken("john-doe");
        assertEquals("john-doe", jwtUtil.getSubject(token));
    }

    @Test
    void getUsernameFromToken_returnsUsername() {
        String token = jwtUtil.generateToken("jane-doe");
        assertEquals("jane-doe", jwtUtil.getUsernameFromToken(token));
    }

    // --- getTokenId / getTokenIdFromToken ---

    @Test
    void getTokenId_returnsJti() {
        String token = jwtUtil.generateToken("user");
        assertNotNull(jwtUtil.getTokenId(token));
        assertFalse(jwtUtil.getTokenId(token).isBlank());
    }

    @Test
    void getTokenIdFromToken_returnsJti() {
        String token = jwtUtil.generateToken("user");
        assertNotNull(jwtUtil.getTokenIdFromToken(token));
    }

    // --- getClaim ---

    @Test
    void getClaim_returnsTypedValue() {
        String token = jwtUtil.generateToken("user", Map.of("score", 99));
        Integer score = jwtUtil.getClaim(token, "score", Integer.class);
        assertEquals(99, score);
    }

    @Test
    void getClaim_withMissingClaim_returnsNull() {
        String token = jwtUtil.generateToken("user");
        assertNull(jwtUtil.getClaim(token, "nonexistent", String.class));
    }

    // --- getExpirationMs / getExpirationFromToken ---

    @Test
    void getExpirationMs_returnsPositiveTtl() {
        String token = jwtUtil.generateToken("user");
        long ttl = jwtUtil.getExpirationMs(token);
        assertTrue(ttl > 0);
        assertTrue(ttl <= EXPIRATION);
    }

    @Test
    void getExpirationFromToken_returnsPositiveTtl() {
        String token = jwtUtil.generateToken("user");
        long ttl = jwtUtil.getExpirationFromToken(token);
        assertTrue(ttl > 0);
    }

    // --- getAllClaims ---

    @Test
    void getAllClaims_returnsClaimsMap() {
        String token = jwtUtil.generateToken("user", Map.of("k1", "v1", "k2", 2));
        Map<String, Object> all = jwtUtil.getAllClaims(token);
        assertEquals("user", all.get("sub"));
        assertEquals("v1", all.get("k1"));
        assertEquals(2, all.get("k2"));
    }

    // --- getClaims ---

    @Test
    void getClaims_returnsClaimsObject() {
        String token = jwtUtil.generateToken("alice");
        Claims claims = jwtUtil.getClaims(token);
        assertEquals("alice", claims.getSubject());
        assertNotNull(claims.getId());
        assertNotNull(claims.getIssuedAt());
        assertNotNull(claims.getExpiration());
    }
}
