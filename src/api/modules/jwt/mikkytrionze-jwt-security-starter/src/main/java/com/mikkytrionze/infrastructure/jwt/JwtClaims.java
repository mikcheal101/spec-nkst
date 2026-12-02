package com.mikkytrionze.infrastructure.jwt;

import io.jsonwebtoken.Claims;

import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class JwtClaims {

    private final Claims delegate;

    public JwtClaims(Claims delegate) {
        this.delegate = delegate;
    }

    public String subject() { return delegate.getSubject(); }
    public String jti() { return delegate.getId(); }
    public String type() { return delegate.get("type", String.class); }

    @SuppressWarnings("unchecked")
    public Set<String> authorities() {
        var raw = delegate.get("authorities", List.class);
        if (raw == null) return Set.of();
        return ((List<String>) raw).stream().map(Object::toString).collect(Collectors.toSet());
    }

    public Date issuedAt() { return delegate.getIssuedAt(); }
    public Date expiration() { return delegate.getExpiration(); }

    public <T> T get(String name, Class<T> type) { return delegate.get(name, type); }
}
