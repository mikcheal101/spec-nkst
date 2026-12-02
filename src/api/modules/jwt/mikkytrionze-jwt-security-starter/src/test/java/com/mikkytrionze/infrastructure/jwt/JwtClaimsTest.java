package com.mikkytrionze.infrastructure.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JwtClaimsTest {

    private Claims delegate;
    private JwtClaims jwtClaims;

    @BeforeEach
    void setUp() {
        delegate = Jwts.claims()
                .id("test-jti")
                .subject("test-user")
                .add("type", "access")
                .add("authorities", List.of("ROLE_USER", "ROLE_ADMIN"))
                .issuedAt(new Date(1000))
                .expiration(new Date(2000))
                .build();
        jwtClaims = new JwtClaims(delegate);
    }

    @Test
    void subject() {
        assertEquals("test-user", jwtClaims.subject());
    }

    @Test
    void jti() {
        assertEquals("test-jti", jwtClaims.jti());
    }

    @Test
    void type() {
        assertEquals("access", jwtClaims.type());
    }

    @Test
    void authorities() {
        assertEquals(Set.of("ROLE_USER", "ROLE_ADMIN"), jwtClaims.authorities());
    }

    @Test
    void authorities_whenNull_returnsEmptySet() {
        Claims noAuth = Jwts.claims().subject("u").build();
        JwtClaims c = new JwtClaims(noAuth);
        assertTrue(c.authorities().isEmpty());
    }

    @Test
    void issuedAt() {
        assertEquals(new Date(1000), jwtClaims.issuedAt());
    }

    @Test
    void expiration() {
        assertEquals(new Date(2000), jwtClaims.expiration());
    }

    @Test
    void get() {
        assertEquals("access", jwtClaims.get("type", String.class));
    }

    @Test
    void get_withMissingClaim_returnsNull() {
        assertNull(jwtClaims.get("nonexistent", String.class));
    }
}
