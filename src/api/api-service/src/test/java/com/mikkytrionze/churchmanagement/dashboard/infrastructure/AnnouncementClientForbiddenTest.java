package com.mikkytrionze.churchmanagement.dashboard.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterUnavailableReason;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** T085 - unauthorized announcement provider response. */
class AnnouncementClientForbiddenTest {

    @Test
    void unauthorizedMapsToForbidden() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/announcements/count", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            byte[] payload = "{\"count\":0}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(401, payload.length);
            exchange.getResponseBody().write(payload);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            assertThat(new AnnouncementClient(baseUrl, 250).count().reason())
                    .isEqualTo(CounterUnavailableReason.FORBIDDEN);
        } finally {
            server.stop(0);
        }
    }
}
