package contrib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import contrib.config.ErrorHandler;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

// Paystack URI rules: reference encodes as one segment, https allowlist enforced.
class PaystackClientUriTest {

  static HttpServer server;
  static final AtomicReference<String> RAW_PATH = new AtomicReference<>();

  final ObjectMapper mapper = new ObjectMapper();

  @BeforeAll
  static void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      RAW_PATH.set(exchange.getRequestURI().getRawPath());
      byte[] out = "{\"data\":{\"status\":\"success\",\"amount\":5000,\"currency\":\"NGN\"}}"
          .getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, out.length);
      try (OutputStream stream = exchange.getResponseBody()) {
        stream.write(out);
      }
      exchange.close();
    });
    server.start();
  }

  @AfterAll
  static void stop() {
    server.stop(0);
  }

  PaystackClient client(String baseUrl) {
    return client(baseUrl, "");
  }

  PaystackClient client(String baseUrl, String stubHosts) {
    return new PaystackClient(baseUrl, "sk_test_only", 500, 1, 1L, stubHosts, mapper);
  }

  @Test
  void verifyEncodesReferenceAsOneSegment() {
    PaystackClient client = client("http://127.0.0.1:" + server.getAddress().getPort());
    PaystackClient.Verification verification = client.verify("ref/with space", "corr-1");
    assertTrue(verification.success());
    assertEquals("/transaction/verify/ref%2Fwith%20space", RAW_PATH.get());
  }

  @Test
  void templateVariableWithSlashIsNotAPathTraversal() {
    URI uri = client("https://api.paystack.co").uri("/transaction/verify/{reference}", "a/b");
    assertEquals("/transaction/verify/a%2Fb", uri.getRawPath());
  }

  @Test
  void httpsPaystackHostsAreAllowlisted() {
    assertEquals("https", client("https://api.paystack.co").uri("/transaction/initialize").getScheme());
    assertEquals("sub.paystack.co",
        client("https://sub.paystack.co").uri("/transaction/initialize").getHost());
  }

  @Test
  void httpLoopbackStubsAreAllowlisted() {
    assertTrue(client("http://127.0.0.1:9").uri("/transaction/initialize").getScheme().equals("http"));
    assertTrue(client("http://localhost:9").uri("/transaction/initialize").getScheme().equals("http"));
    assertTrue(client("http://127.0.0.1:9/").uri("/transaction/initialize").getScheme().equals("http"));
  }

  @Test
  void httpNonLoopbackAndUnknownHostsAreRejected() {
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client("http://example.com").verify("ref", "corr-2"));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client("https://evil.example.com").verify("ref", "corr-3"));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client("ftp://api.paystack.co").verify("ref", "corr-4"));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client("not-a-uri::::").verify("ref", "corr-5"));
  }

  @Test
  void stubHostIsRejectedWithoutExplicitAllowlist() {
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client("http://paystack-stub:8080").verify("ref", "corr-6"));
  }

  @Test
  void configuredStubHostBuildsHttpUriOnPort8080() {
    URI uri = client("http://paystack-stub:8080", "paystack-stub").uri("/transaction/initialize");
    assertEquals("http", uri.getScheme());
    assertEquals("paystack-stub", uri.getHost());
    assertEquals(8080, uri.getPort());
  }

  @Test
  void stubAllowlistDoesNotPermitOtherHosts() {
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client("http://evil.example:8080", "paystack-stub").verify("ref", "corr-7"));
  }

  @Test
  void trailingSlashBaseStillBuildsOnePath() {
    URI uri = client("http://127.0.0.1:9/").uri("/transaction/initialize");
    assertEquals("/transaction/initialize", uri.getRawPath());
  }
}
