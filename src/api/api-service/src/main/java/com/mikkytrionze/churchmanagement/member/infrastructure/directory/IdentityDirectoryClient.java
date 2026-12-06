package com.mikkytrionze.churchmanagement.member.infrastructure.directory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.shared.http.HttpStatusFamily;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/**
 * Service-token-guarded, read-only identity lookup used only by the account-only directory
 * projection. Fails closed (empty result) for a blank token, a non-2xx response, a timeout, or
 * a malformed body. Response fields are never logged.
 */
@Slf4j
@Component
public class IdentityDirectoryClient {

    private static final String DEFAULT_PATH = "/internal/v1/users/{userId}/directory-profile";

    private final String baseUrl;
    private final String serviceToken;
    private final String directoryPath;
    private final long requestTimeoutMs;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public IdentityDirectoryClient(
            @Value("${services.auth.url:}") String baseUrl,
            @Value("${services.auth.internal-token:}") String serviceToken,
            @Value("${services.auth.directory-path:" + DEFAULT_PATH + "}") String directoryPath,
            @Value("${services.auth.connect-timeout-ms:2000}") long connectTimeoutMs,
            @Value("${services.auth.read-timeout-ms:5000}") long requestTimeoutMs) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        this.serviceToken = serviceToken == null ? "" : serviceToken;
        this.directoryPath = directoryPath == null || directoryPath.isBlank() ? DEFAULT_PATH : directoryPath;
        this.requestTimeoutMs = Math.max(1L, requestTimeoutMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(1L, connectTimeoutMs)))
                .build();
    }

    public Optional<DirectoryIdentity> find(Long userId) {
        if (userId == null || serviceToken.isBlank() || baseUrl.isBlank()) {
            return Optional.empty();
        }
        try {
            String path = directoryPath.replace("{userId}",
                    URLEncoder.encode(String.valueOf(userId), StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path))
                    .timeout(Duration.ofMillis(requestTimeoutMs))
                    .header("Accept", "application/json")
                    .header("X-Internal-Service-Token", serviceToken)
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / HttpStatusFamily.DIVISOR != HttpStatusFamily.SUCCESS) {
                log.warn("Identity directory lookup rejected: status={}", response.statusCode());
                return Optional.empty();
            }
            return parse(response.body());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception transport) {
            log.warn("Identity directory lookup unavailable: {}", transport.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Optional<DirectoryIdentity> parse(String body) {
        try {
            JsonNode node = objectMapper.readTree(body);
            if (!node.hasNonNull("userId")) {
                return Optional.empty();
            }
            return Optional.of(new DirectoryIdentity(
                    node.get("userId").asLong(),
                    text(node, "username"),
                    text(node, "fullName"),
                    text(node, "email"),
                    text(node, "phoneNumber")));
        } catch (Exception malformed) {
            return Optional.empty();
        }
    }

    private String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }

    public record DirectoryIdentity(Long userId, String username, String fullName,
                                    String email, String phoneNumber) {
        @Override
        public String toString() {
            return "DirectoryIdentity[userId=" + userId + "]";
        }
    }
}
