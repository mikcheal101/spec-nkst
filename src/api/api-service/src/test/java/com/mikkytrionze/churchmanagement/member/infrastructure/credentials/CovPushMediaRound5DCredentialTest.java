package com.mikkytrionze.churchmanagement.member.infrastructure.credentials;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient.ProvisionResult;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * T081 round-5: pins reachable {@link CredentialProvisioningClient} misses.
 */
class CovPushMediaRound5DCredentialTest {

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private volatile java.util.function.BiConsumer<com.sun.net.httpserver.HttpExchange, byte[]>
            writer = (exchange, bytes) -> {
            };
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            byte[] body = exchange.getRequestBody().readAllBytes();
            writer.accept(exchange, body);
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private void respond(int status, String body) {
        writer = (exchange, ignored) -> {
            try {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            } catch (IOException failed) {
                throw new RuntimeException(failed);
            }
        };
    }

    private CredentialProvisioningClient client(String url, String token, long timeout) {
        return new CredentialProvisioningClient(url, token, 500, timeout);
    }

    @Test
    void nullAndBlankConfigNeverCalls() {
        ProvisionResult nulls = client(null, null, 2000).provision(7L, "u", List.of("R"));
        assertEquals("FAILED", nulls.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_NOT_CONFIGURED", nulls.errorCode());

        ProvisionResult blanks = client("  ", "   ", 2000).provision(7L, "u", List.of("R"));
        assertEquals("CREDENTIAL_PROVISIONING_NOT_CONFIGURED", blanks.errorCode());
        assertEquals(0, calls.get());

        assertFalse(client(null, null, 2000).relink(7L, "u"));
        assertFalse(client("", "secret", 2000).relink(7L, "u"));
        assertFalse(client(baseUrl, "  ", 2000).relink(7L, "u"));
        assertEquals(0, calls.get());
    }

    @Test
    void trailingSlashesTrimmedAndTimeoutFloored() {
        CredentialProvisioningClient trimmed =
                new CredentialProvisioningClient(baseUrl + "///", "secret", 0, 0);
        respond(200, "{\"username\":\"u\",\"replayed\":false}");
        ProvisionResult result = trimmed.provision(7L, "u", null);
        assertEquals("PENDING", result.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_TIMEOUT", result.errorCode());
    }

    @Test
    void nullRolesSerializesEmptyAndMinimalSuccessUsesFallbacks() {
        final String[] seen = new String[1];
        writer = (exchange, body) -> {
            seen[0] = new String(body, StandardCharsets.UTF_8);
            try {
                byte[] out = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, out.length);
                exchange.getResponseBody().write(out);
                exchange.close();
            } catch (IOException failed) {
                throw new RuntimeException(failed);
            }
        };
        ProvisionResult result = client(baseUrl, "secret", 2000).provision(7L, "fallback-u", null);
        assertEquals("ISSUED", result.credentialStatus());
        assertEquals("fallback-u", result.username());
        assertNull(result.temporaryPassword());
        assertNull(result.expiresAt());
        assertFalse(result.replayed());
        assertTrue(seen[0].contains("\"roles\":[]"));
    }

    @Test
    void partialSuccessKeepsPasswordWithoutExpiry() {
        respond(200, "{\"username\":\"u\",\"temporaryPassword\":\"once\",\"replayed\":false}");
        ProvisionResult result = client(baseUrl, "secret", 2000).provision(7L, "u", List.of());
        assertEquals("once", result.temporaryPassword());
        assertNull(result.expiresAt());
        assertFalse(result.replayed());
    }

    @Test
    void expiresAtAndReplayedBothSides() {
        respond(200, """
                {"username":"u","temporaryPassword":"p",
                 "expiresAt":"2027-01-01T00:00:00Z","replayed":true}
                """);
        ProvisionResult replayed = client(baseUrl, "secret", 2000).provision(7L, "u", List.of());
        assertTrue(replayed.replayed());
        assertEquals(Instant.parse("2027-01-01T00:00:00Z"), replayed.expiresAt());
    }

    @Test
    void status408BecomesPending() {
        respond(408, "{\"code\":\"TIMEOUT\"}");
        ProvisionResult result = client(baseUrl, "secret", 2000).provision(7L, "u", List.of());
        assertEquals("PENDING", result.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_TIMEOUT", result.errorCode());
    }

    @Test
    void transportFailureBecomesPendingAndRelinkFalse() {
        CredentialProvisioningClient refused =
                new CredentialProvisioningClient("http://127.0.0.1:1", "secret", 50, 300);
        ProvisionResult result = refused.provision(7L, "u", List.of());
        assertEquals("PENDING", result.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_UNAVAILABLE", result.errorCode());
        assertFalse(refused.relink(7L, "u"));
    }

    @Test
    void createdStatusCountsAsSuccess() {
        respond(201, "{\"username\":\"u\",\"replayed\":false}");
        assertTrue(client(baseUrl, "secret", 2000).relink(7L, "u"));
        respond(500, "{\"code\":\"X\"}");
        assertFalse(client(baseUrl, "secret", 2000).relink(7L, "u"));
    }

    @Test
    void blankCodeFallsBackAndInvalidExpiryFails() {
        respond(409, "{\"code\":\"   \"}");
        ProvisionResult blank = client(baseUrl, "secret", 2000).provision(7L, "u", List.of());
        assertEquals("FAILED", blank.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_FAILED", blank.errorCode());

        respond(200, "{\"username\":\"u\",\"expiresAt\":\"not-a-time\"}");
        ProvisionResult badTime = client(baseUrl, "secret", 2000).provision(7L, "u", List.of());
        assertEquals("FAILED", badTime.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_INVALID_RESPONSE", badTime.errorCode());
    }
}
