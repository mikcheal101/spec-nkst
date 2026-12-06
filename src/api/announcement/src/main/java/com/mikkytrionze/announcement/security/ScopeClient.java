package com.mikkytrionze.announcement.security;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Resolves the caller's church scope from the authoritative api-service. The announcement
 * database does not contain users, scopes, or assignments, so local SQL alone can only ever
 * return an empty (fail-closed) scope.
 */
@Slf4j
@Component
public class ScopeClient {

    private final RestClient restClient;

    public ScopeClient(@Value("${api.service.url:http://localhost:82}") String baseUrl) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    public List<Long> scopedChurchIds() {
        String authorization = bearerToken();
        if (authorization == null) {
            return List.of();
        }
        try {
            ScopeResponse response = restClient.get()
                    .uri("/api/v1/internal/scopes")
                    .header(AuthHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .body(ScopeResponse.class);
            if (response == null || response.unrestricted() || response.churchIds() == null) {
                return List.of();
            }
            return response.churchIds();
        } catch (RuntimeException exception) {
            log.warn("Failed to resolve church scope from api-service: {}", exception.getMessage());
            return List.of();
        }
    }

    private String bearerToken() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            String header = attributes.getRequest().getHeader(AuthHeaders.AUTHORIZATION);
            if (header != null && !header.isBlank()) {
                return header;
            }
        }
        return null;
    }

    public record ScopeResponse(boolean unrestricted, List<Long> churchIds) {
    }
}
