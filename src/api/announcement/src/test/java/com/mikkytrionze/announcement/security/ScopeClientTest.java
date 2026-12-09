package com.mikkytrionze.announcement.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Closes the {@link ScopeClient} branches without network access: a loopback
 * {@link HttpServer} plays the api-service scope endpoint, and requests without
 * an authorization header fail closed to an empty scope.
 */
class ScopeClientTest {

    private HttpServer server;

    @BeforeEach
    void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @AfterEach
    void stopServer() {
        RequestContextHolder.resetRequestAttributes();
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Test
    void noRequestContextFailsClosed() {
        ScopeClient client = new ScopeClient("http://127.0.0.1:9");

        assertThat(client.scopedChurchIds()).isEmpty();
    }

    @Test
    void requestWithoutAuthorizationHeaderFailsClosed() {
        ScopeClient client = new ScopeClient("http://127.0.0.1:9");
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));

        assertThat(client.scopedChurchIds()).isEmpty();
    }

    @Test
    void blankAuthorizationHeaderFailsClosed() {
        ScopeClient client = new ScopeClient("http://127.0.0.1:9");
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletRequest.addHeader(AuthHeaders.AUTHORIZATION, "   ");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));

        assertThat(client.scopedChurchIds()).isEmpty();
    }

    @Test
    void serverChurchIdsAreReturned() {
        ScopeClient client = new ScopeClient(startServer(200, "{\"unrestricted\":false,\"churchIds\":[3,7]}"));
        withAuthorizationHeader("Bearer token-123");

        assertThat(client.scopedChurchIds()).containsExactly(3L, 7L);
    }

    @Test
    void unrestrictedScopeFailsClosed() {
        ScopeClient client = new ScopeClient(startServer(200, "{\"unrestricted\":true,\"churchIds\":[3]}"));
        withAuthorizationHeader("Bearer token-123");

        assertThat(client.scopedChurchIds()).isEmpty();
    }

    @Test
    void missingChurchIdsFailClosed() {
        ScopeClient client = new ScopeClient(startServer(200, "{\"unrestricted\":false}"));
        withAuthorizationHeader("Bearer token-123");

        assertThat(client.scopedChurchIds()).isEmpty();
    }

    @Test
    void errorStatusFallsClosed() {
        ScopeClient client = new ScopeClient(startServer(500, "{\"error\":\"boom\"}"));
        withAuthorizationHeader("Bearer token-123");

        assertThat(client.scopedChurchIds()).isEmpty();
    }

    @Test
    void emptyBodyFallsClosed() {
        ScopeClient client = new ScopeClient(startServer(200, null));
        withAuthorizationHeader("Bearer token-123");

        assertThat(client.scopedChurchIds()).isEmpty();
    }

    private void withAuthorizationHeader(String value) {
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletRequest.addHeader(AuthHeaders.AUTHORIZATION, value);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));
    }

    private String startServer(int status, String body) {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            byte[] payload = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
            server.createContext("/api/v1/internal/scopes", exchange -> {
                try {
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status, payload.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(payload);
                    }
                } finally {
                    exchange.close();
                }
            });
            server.start();
            return "http://127.0.0.1:" + server.getAddress().getPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
