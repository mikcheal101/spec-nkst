package com.mikkytrionze.churchmanagement.member.infrastructure.directory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * T081 round-4 directory-client push: reachable fail-closed misses in
 * {@link IdentityDirectoryClient} against {@code jacoco.xml} (2026-12-09) —
 * null guards, default-path fallback, transport failure, sparse bodies and
 * the redacted {@code toString}.
 *
 * <p>Unreachable (documented, not forced): the {@code InterruptedException}
 * catch — it requires a thread interrupt landing mid-send and cannot be
 * triggered deterministically without flakiness.
 */
class CovPushInfraRound4DirectoryTest {

    private HttpServer server;
    private final AtomicReference<String> tokenSeen = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String body = "{\"userId\":7,\"username\":\"admin-a\",\"fullName\":\"Admin A\","
            + "\"email\":\"a@example.test\",\"phoneNumber\":\"080\"}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/users", exchange -> {
            tokenSeen.set(exchange.getRequestHeaders().getFirst("X-Internal-Service-Token"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private IdentityDirectoryClient client(String token, String path) {
        return new IdentityDirectoryClient(baseUrl(), token, path, 500, 1000);
    }

    @Test
    void nullBaseUrlFailsClosedWithoutCalling() {
        var result = new IdentityDirectoryClient(null, "service-secret",
                "/internal/v1/users/{userId}/directory-profile", 500, 1000).find(7L);

        assertTrue(result.isEmpty());
        assertNull(tokenSeen.get());
    }

    @Test
    void nullServiceTokenFailsClosedWithoutCalling() {
        assertTrue(client(null, "/internal/v1/users/{userId}/directory-profile").find(7L).isEmpty());
        assertNull(tokenSeen.get());
    }

    @Test
    void nullDirectoryPathFallsBackToDefault() {
        var identity = client("service-secret", null).find(7L);

        assertTrue(identity.isPresent());
        assertEquals(7L, identity.get().userId());
        assertEquals("admin-a", identity.get().username());
    }

    @Test
    void blankDirectoryPathFallsBackToDefault() {
        var identity = client("service-secret", "  ").find(7L);

        assertTrue(identity.isPresent());
        assertEquals(7L, identity.get().userId());
    }

    @Test
    void baseUrlTrailingSlashIsNormalized() {
        var identity = new IdentityDirectoryClient(baseUrl() + "///", "service-secret",
                "/internal/v1/users/{userId}/directory-profile", 500, 1000).find(7L);

        assertTrue(identity.isPresent());
        assertEquals("service-secret", tokenSeen.get());
    }

    @Test
    void nullUserIdFailsClosedWithoutCalling() {
        assertTrue(client("service-secret",
                "/internal/v1/users/{userId}/directory-profile").find(null).isEmpty());
        assertNull(tokenSeen.get());
    }

    @Test
    void transportFailureFailsClosed() throws IOException {
        int closedPort;
        // Test helper only: the socket reserves-then-closes a port to simulate
        // transport failure — no traffic ever flows; the client connects to the
        // 127.0.0.1 closed port expecting failure, and the socket is closed
        // immediately via try-with-resources.
        // nosemgrep: java.lang.security.audit.crypto.unencrypted-socket.unencrypted-socket
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        IdentityDirectoryClient offline = new IdentityDirectoryClient(
                "http://127.0.0.1:" + closedPort, "service-secret",
                "/internal/v1/users/{userId}/directory-profile", 500, 500);

        assertTrue(offline.find(7L).isEmpty());
    }

    @Test
    void sparseBodyMapsNullsForMissingFields() {
        body = "{\"userId\":7}";

        var identity = client("service-secret",
                "/internal/v1/users/{userId}/directory-profile").find(7L);

        assertTrue(identity.isPresent());
        assertEquals(7L, identity.get().userId());
        assertNull(identity.get().username());
        assertNull(identity.get().fullName());
        assertNull(identity.get().email());
        assertNull(identity.get().phoneNumber());
    }

    @Test
    void toStringNeverLogsSensitiveFields() {
        body = "{\"userId\":7}";

        var identity = client("service-secret",
                "/internal/v1/users/{userId}/directory-profile").find(7L);

        assertTrue(identity.isPresent());
        String text = identity.get().toString();
        assertTrue(text.contains("7"));
        assertFalse(text.contains("admin-a"));
        assertFalse(text.contains("a@example.test"));
    }
}
