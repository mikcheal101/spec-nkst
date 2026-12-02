package com.mikkytrionze.infrastructure.jwt;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtPropertiesTest {

    @Test
    void defaultValues() {
        JwtProperties props = new JwtProperties();
        assertNull(props.getSecret());
        assertEquals(3600000L, props.getExpiration());
        assertEquals(86400000L, props.getRefreshExpiration());
    }

    @Test
    void setAndGetSecret() {
        JwtProperties props = new JwtProperties();
        props.setSecret("my-secret");
        assertEquals("my-secret", props.getSecret());
    }

    @Test
    void setAndGetExpiration() {
        JwtProperties props = new JwtProperties();
        props.setExpiration(5000L);
        assertEquals(5000L, props.getExpiration());
    }

    @Test
    void setAndGetRefreshExpiration() {
        JwtProperties props = new JwtProperties();
        props.setRefreshExpiration(7000000L);
        assertEquals(7000000L, props.getRefreshExpiration());
    }
}
