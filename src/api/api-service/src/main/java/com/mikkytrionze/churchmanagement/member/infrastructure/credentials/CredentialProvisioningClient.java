package com.mikkytrionze.churchmanagement.member.infrastructure.credentials;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.shared.http.HttpStatusFamily;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Private service-to-service client for auth-owned credential provisioning. Never logs or
 * stores the returned plaintext beyond the single create response.
 */
@Slf4j
@Component
public class CredentialProvisioningClient {

    private static final String PROVISION_PATH = "/internal/v1/credentials/provision";
    private static final String RELINK_PATH = "/internal/v1/credentials/relink";

    private final String baseUrl;
    private final String serviceToken;
    private final HttpClient httpClient;
    private final long requestTimeoutMs;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public CredentialProvisioningClient(
            @Value("${services.auth.url:}") String baseUrl,
            @Value("${services.auth.internal-token:}") String serviceToken,
            @Value("${services.auth.connect-timeout-ms:2000}") long connectTimeoutMs,
            @Value("${services.auth.provision-timeout-ms:5000}") long requestTimeoutMs) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        this.serviceToken = serviceToken == null ? "" : serviceToken;
        this.requestTimeoutMs = Math.max(1L, requestTimeoutMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(1L, connectTimeoutMs)))
                .build();
    }

    public ProvisionResult provision(Long memberId, String username, List<String> roles) {
        if (serviceToken.isBlank() || baseUrl.isBlank()) {
            return ProvisionResult.failed("CREDENTIAL_PROVISIONING_NOT_CONFIGURED");
        }
        try {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "memberId", memberId,
                    "username", username,
                    "roles", roles == null ? List.of() : roles));
            HttpResponse<String> response = send(PROVISION_PATH, payload);
            if (response.statusCode() / HttpStatusFamily.DIVISOR == HttpStatusFamily.SUCCESS) {
                return parseSuccess(response.body(), username);
            }
            if (response.statusCode() == 408 || response.statusCode() == 504) {
                return ProvisionResult.pending("CREDENTIAL_PROVISIONING_TIMEOUT");
            }
            return ProvisionResult.failed(readCode(response.body(), "CREDENTIAL_PROVISIONING_FAILED"));
        } catch (HttpTimeoutException timeout) {
            return ProvisionResult.pending("CREDENTIAL_PROVISIONING_TIMEOUT");
        } catch (Exception transport) {
            log.warn("Credential provisioning transport failure: {}", transport.getClass().getSimpleName());
            return ProvisionResult.pending("CREDENTIAL_PROVISIONING_UNAVAILABLE");
        }
    }

    public boolean relink(Long memberId, String username) {
        if (serviceToken.isBlank() || baseUrl.isBlank()) return false;
        try {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "memberId", memberId,
                    "username", username));
            HttpResponse<String> response = send(RELINK_PATH, payload);
            return response.statusCode() / HttpStatusFamily.DIVISOR == HttpStatusFamily.SUCCESS;
        } catch (Exception transport) {
            log.warn("Credential relink transport failure: {}", transport.getClass().getSimpleName());
            return false;
        }
    }

    private HttpResponse<String> send(String path, String payload) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + path))
                .timeout(Duration.ofMillis(requestTimeoutMs))
                .header("Content-Type", "application/json")
                .header("X-Internal-Service-Token", serviceToken)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private ProvisionResult parseSuccess(String body, String fallbackUsername) {
        try {
            JsonNode node = objectMapper.readTree(body);
            String username = node.path("username").asText(fallbackUsername);
            String temporaryPassword = node.hasNonNull("temporaryPassword")
                    ? node.get("temporaryPassword").asText()
                    : null;
            Instant expiresAt = node.hasNonNull("expiresAt")
                    ? Instant.parse(node.get("expiresAt").asText())
                    : null;
            boolean replayed = node.path("replayed").asBoolean(false);
            return new ProvisionResult("ISSUED", username, temporaryPassword, expiresAt,
                    replayed, null);
        } catch (Exception malformed) {
            return ProvisionResult.failed("CREDENTIAL_PROVISIONING_INVALID_RESPONSE");
        }
    }

    private String readCode(String body, String fallback) {
        try {
            JsonNode node = objectMapper.readTree(body);
            String code = node.path("code").asText("");
            return code.isBlank() ? fallback : code;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    public record ProvisionResult(String credentialStatus, String username,
                                  String temporaryPassword, Instant expiresAt,
                                  boolean replayed, String errorCode) {

        public static ProvisionResult failed(String code) {
            return new ProvisionResult("FAILED", null, null, null, false, code);
        }

        public static ProvisionResult pending(String code) {
            return new ProvisionResult("PENDING", null, null, null, false, code);
        }
    }
}
