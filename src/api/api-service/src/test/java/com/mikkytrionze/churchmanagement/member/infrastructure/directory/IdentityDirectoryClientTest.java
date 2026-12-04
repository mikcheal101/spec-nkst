package com.mikkytrionze.churchmanagement.member.infrastructure.directory;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class IdentityDirectoryClientTest {

    private HttpServer server;
    private final AtomicReference<String> tokenSeen = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String body = "{\"userId\":7,\"username\":\"admin-a\",\"fullName\":\"Admin A\"," +
            "\"email\":\"a@example.test\",\"phoneNumber\":\"080\"}";

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/users/7/directory-profile", exchange -> {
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

    private IdentityDirectoryClient client(String token) {
        return new IdentityDirectoryClient(baseUrl(), token,
                "/internal/v1/users/{userId}/directory-profile", 500, 1000);
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void sendsTheInternalServiceTokenAndMapsAllowListedFields() {
        var identity = client("service-secret").find(7L);

        assertThat(tokenSeen.get()).isEqualTo("service-secret");
        assertThat(identity).isPresent();
        assertThat(identity.get().userId()).isEqualTo(7L);
        assertThat(identity.get().username()).isEqualTo("admin-a");
        assertThat(identity.get().fullName()).isEqualTo("Admin A");
    }

    @Test
    void blankTokenFailsClosedWithoutCalling() {
        assertThat(client("  ").find(7L)).isEmpty();
        assertThat(tokenSeen.get()).isNull();
    }

    @Test
    void non2xxFailsClosed() {
        status = 403;

        assertThat(client("service-secret").find(7L)).isEmpty();
    }

    @Test
    void malformedBodyFailsClosed() {
        body = "not-json";

        assertThat(client("service-secret").find(7L)).isEmpty();
    }

    @Test
    void missingUserIdFailsClosed() {
        body = "{\"username\":\"admin-a\"}";

        assertThat(client("service-secret").find(7L)).isEmpty();
    }

    @Test
    void blankBaseUrlFailsClosed() {
        assertThat(new IdentityDirectoryClient("", "service-secret",
                "/internal/v1/users/{userId}/directory-profile", 500, 1000).find(7L)).isEmpty();
    }
}
