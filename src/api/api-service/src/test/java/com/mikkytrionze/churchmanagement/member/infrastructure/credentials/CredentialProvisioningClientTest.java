package com.mikkytrionze.churchmanagement.member.infrastructure.credentials;

import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient.ProvisionResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * US2/T051. Verifies the private provisioning contract: success and completion return the
 * plaintext exactly once, a replay never does, timeouts stay recoverable as PENDING, protocol
 * or server rejections become FAILED with a secret-free code, and an unconfigured token never
 * calls auth at all.
 */
class CredentialProvisioningClientTest {

    private HttpServer server;
    private final AtomicReference<HttpHandler> handler = new AtomicReference<>();
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicReference<String> lastToken = new AtomicReference<>();
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            lastToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"));
            lastPath.set(exchange.getRequestURI().getPath());
            handler.get().handle(exchange);
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private CredentialProvisioningClient client(long timeoutMs) {
        return new CredentialProvisioningClient(baseUrl, "internal-secret", 500, timeoutMs);
    }

    private void respond(int status, String body) {
        handler.set(exchange -> write(exchange, status, body));
    }

    private static void write(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @Test
    void successReturnsIssuedCredentialWithPlaintextOnce() {
        respond(200, """
                {"userId":1,"username":"2348012345678","temporaryPassword":"Gen!Passw0rd1",
                 "expiresAt":"2027-01-01T00:00:00Z","replayed":false,"credentialStatus":"ISSUED"}
                """);

        ProvisionResult result = client(2000).provision(7L, "2348012345678", List.of("MEMBER_BAPTISED"));

        assertEquals("ISSUED", result.credentialStatus());
        assertEquals("2348012345678", result.username());
        assertEquals("Gen!Passw0rd1", result.temporaryPassword());
        assertEquals(Instant.parse("2027-01-01T00:00:00Z"), result.expiresAt());
        assertFalse(result.replayed());
        assertNull(result.errorCode());
        assertEquals("/internal/v1/credentials/provision", lastPath.get());
        assertEquals("internal-secret", lastToken.get());
        assertTrue(lastBody.get().contains("\"memberId\":7"));
        assertTrue(lastBody.get().contains("\"username\":\"2348012345678\""));
        assertTrue(lastBody.get().contains("MEMBER_BAPTISED"));
    }

    @Test
    void completionOfCredentialLessAccountReturnsPlaintextOnce() {
        respond(200, """
                {"username":"new-member","temporaryPassword":"OnceOnly!Passw0rd2",
                 "expiresAt":"2027-01-01T00:00:00Z","replayed":false}
                """);

        ProvisionResult result = client(2000).provision(8L, "new-member", List.of());

        assertEquals("ISSUED", result.credentialStatus());
        assertFalse(result.replayed());
        assertEquals("OnceOnly!Passw0rd2", result.temporaryPassword());
        assertEquals(1, calls.get());
    }

    @Test
    void repeatReturnsReplayedWithoutPlaintext() {
        respond(200, """
                {"username":"2348012345678","temporaryPassword":null,
                 "expiresAt":"2027-01-01T00:00:00Z","replayed":true}
                """);

        ProvisionResult result = client(2000).provision(7L, "2348012345678", List.of());

        assertEquals("ISSUED", result.credentialStatus());
        assertTrue(result.replayed());
        assertNull(result.temporaryPassword());
        assertEquals(Instant.parse("2027-01-01T00:00:00Z"), result.expiresAt());
    }

    @Test
    void requestTimeoutBecomesPendingWithoutLeakingSecrets() {
        handler.set(exchange -> {
            try {
                Thread.sleep(500);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            write(exchange, 200, "{\"temporaryPassword\":\"late\"}");
        });

        ProvisionResult result = client(100).provision(7L, "2348012345678", List.of());

        assertEquals("PENDING", result.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_TIMEOUT", result.errorCode());
        assertNull(result.temporaryPassword());
    }

    @Test
    void gatewayTimeoutStatusBecomesPending() {
        respond(504, "{\"code\":\"GATEWAY_TIMEOUT\"}");

        ProvisionResult result = client(2000).provision(7L, "2348012345678", List.of());

        assertEquals("PENDING", result.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_TIMEOUT", result.errorCode());
    }

    @Test
    void clientRejectionBecomesFailedWithServerCode() {
        respond(409, "{\"code\":\"IDENTITY_CONFLICT\",\"message\":\"exists\"}");

        ProvisionResult result = client(2000).provision(7L, "2348012345678", List.of());

        assertEquals("FAILED", result.credentialStatus());
        assertEquals("IDENTITY_CONFLICT", result.errorCode());
        assertNull(result.temporaryPassword());
    }

    @Test
    void serverErrorBecomesFailedWithGenericCode() {
        respond(500, "upstream exploded with internal-secret");

        ProvisionResult result = client(2000).provision(7L, "2348012345678", List.of());

        assertEquals("FAILED", result.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_FAILED", result.errorCode());
        assertNull(result.temporaryPassword());
    }

    @Test
    void malformedSuccessBodyBecomesFailedWithoutPlaintext() {
        respond(200, "not-json");

        ProvisionResult result = client(2000).provision(7L, "2348012345678", List.of());

        assertEquals("FAILED", result.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_INVALID_RESPONSE", result.errorCode());
        assertNull(result.temporaryPassword());
    }

    @Test
    void missingServiceTokenPerformsNoCall() {
        CredentialProvisioningClient unconfigured =
                new CredentialProvisioningClient(baseUrl, "  ", 500, 2000);

        ProvisionResult result = unconfigured.provision(7L, "2348012345678", List.of());

        assertEquals("FAILED", result.credentialStatus());
        assertEquals("CREDENTIAL_PROVISIONING_NOT_CONFIGURED", result.errorCode());
        assertEquals(0, calls.get());
    }

    @Test
    void missingBaseUrlPerformsNoCall() {
        CredentialProvisioningClient unconfigured =
                new CredentialProvisioningClient("", "internal-secret", 500, 2000);

        ProvisionResult result = unconfigured.provision(7L, "2348012345678", List.of());

        assertEquals("FAILED", result.credentialStatus());
        assertEquals(0, calls.get());
    }

    @Test
    void relinkUsesTheInternalEndpointAndReportsSuccess() {
        respond(200, "{\"memberId\":7,\"userId\":1,\"linked\":true}");

        boolean linked = client(2000).relink(7L, "2348012345678");

        assertTrue(linked);
        assertEquals("/internal/v1/credentials/relink", lastPath.get());
        assertTrue(lastBody.get().contains("\"memberId\":7"));
        assertTrue(lastBody.get().contains("\"username\":\"2348012345678\""));
        assertEquals("internal-secret", lastToken.get());
    }

    @Test
    void relinkReturnsFalseWithoutThrowingOnRejection() {
        respond(404, "{\"code\":\"IDENTITY_NOT_FOUND\"}");

        assertFalse(client(2000).relink(7L, "2348012345678"));
    }

    @Test
    void wrongConfiguredTokenStillResultsInServerFailureNotCredential() {
        respond(401, "{\"code\":\"AUTH_UNAUTHORIZED\"}");

        ProvisionResult result = new CredentialProvisioningClient(baseUrl, "wrong-token", 500, 2000)
                .provision(7L, "2348012345678", List.of());

        assertEquals("FAILED", result.credentialStatus());
        assertEquals("AUTH_UNAUTHORIZED", result.errorCode());
        assertNull(result.temporaryPassword());
        assertEquals("wrong-token", lastToken.get());
    }
}
