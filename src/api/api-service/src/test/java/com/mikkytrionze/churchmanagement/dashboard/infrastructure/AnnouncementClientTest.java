package com.mikkytrionze.churchmanagement.dashboard.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterAvailability;
import com.mikkytrionze.churchmanagement.dashboard.api.response.CounterUnavailableReason;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** T085 - bounded announcement provider mapping. */
class AnnouncementClientTest {

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String body = "{\"count\": 5}";
    private volatile long delayMs = 0;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/announcements/count", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, payload.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(payload);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void returnsTheAuthoritativeCountAndForwardsTheBearerToken() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer test-token");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        CounterAvailability availability = new AnnouncementClient(baseUrl, 250).count();

        assertThat(availability).isEqualTo(CounterAvailability.available(5));
        assertThat(authorization.get()).isEqualTo("Bearer test-token");
    }

    @Test
    void forbiddenAndServerErrorsMapToAvailability() {
        status = 403;
        assertThat(new AnnouncementClient(baseUrl, 250).count().reason())
                .isEqualTo(CounterUnavailableReason.FORBIDDEN);

        status = 500;
        CounterAvailability error = new AnnouncementClient(baseUrl, 250).count();
        assertThat(error.status().name()).isEqualTo("ERROR");
        assertThat(error.reason()).isEqualTo(CounterUnavailableReason.PROVIDER_ERROR);
    }

    @Test
    void slowProviderMapsToTimeout() {
        delayMs = 300;

        CounterAvailability availability = new AnnouncementClient(baseUrl, 50).count();

        assertThat(availability.reason()).isEqualTo(CounterUnavailableReason.PROVIDER_TIMEOUT);
    }

    @Test
    void malformedBodyMapsToProviderError() {
        body = "{\"count\":\"many\"}";

        CounterAvailability availability = new AnnouncementClient(baseUrl, 250).count();

        assertThat(availability.status().name()).isEqualTo("ERROR");
        assertThat(availability.reason()).isEqualTo(CounterUnavailableReason.PROVIDER_ERROR);
    }

    @Test
    void otherClientErrorsMapToProviderError() {
        status = 400;

        CounterAvailability availability = new AnnouncementClient(baseUrl, 250).count();

        assertThat(availability.status().name()).isEqualTo("ERROR");
        assertThat(availability.reason()).isEqualTo(CounterUnavailableReason.PROVIDER_ERROR);
    }

    @Test
    void missingAuthorizationHeaderIsNotForwarded() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));

        CounterAvailability availability = new AnnouncementClient(baseUrl, 250).count();

        assertThat(authorization.get()).isNull();
        assertThat(availability).isEqualTo(CounterAvailability.available(5));
    }

    @Test
    void missingConfigurationIsUnavailableWithoutACall() {
        assertThat(new AnnouncementClient("", 250).count().reason())
                .isEqualTo(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
        assertThat(new AnnouncementClient(null, 250).count().reason())
                .isEqualTo(CounterUnavailableReason.NO_PROVIDER_CONFIGURED);
    }

    @Test
    void blankAuthorizationHeaderIsNotForwardedAndEmptyBodyIsAProviderError() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "   ");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        body = "";

        CounterAvailability availability = new AnnouncementClient(baseUrl, 250).count();

        assertThat(authorization.get()).isNull();
        assertThat(availability.reason()).isEqualTo(CounterUnavailableReason.PROVIDER_ERROR);
    }
}
