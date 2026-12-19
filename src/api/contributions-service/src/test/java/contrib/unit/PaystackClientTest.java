package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import contrib.config.ErrorHandler;
import contrib.service.PaystackClient;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

// PaystackClient: retries, failures, and gateway parsing over a JDK HTTP stub.
class PaystackClientTest {

  interface Responder {
    void respond(HttpExchange exchange);
  }

  static HttpServer server;
  static final AtomicReference<Responder> RESPONDER = new AtomicReference<>();
  static final AtomicInteger REQUESTS = new AtomicInteger();

  final ObjectMapper mapper = new ObjectMapper();

  @BeforeAll
  static void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      REQUESTS.incrementAndGet();
      RESPONDER.get().respond(exchange);
    });
    server.start();
  }

  @AfterAll
  static void stop() {
    server.stop(0);
  }

  static String base() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  PaystackClient client(String url, String key, int maxAttempts) {
    return new PaystackClient(url, key, 500, maxAttempts, 1L, "", mapper);
  }

  PaystackClient client(int maxAttempts) {
    return client(base(), "sk_test_only", maxAttempts);
  }

  static void reply(int status, String body) {
    RESPONDER.set(exchange -> respond(exchange, status, body));
  }

  static void respond(HttpExchange exchange, int status, String body) {
    try {
      exchange.getRequestBody().readAllBytes();
      byte[] out = body.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().set("Content-Type", "application/json");
      exchange.sendResponseHeaders(status, out.length == 0 ? -1 : out.length);
      if (out.length == 0) {
        exchange.close();
        return;
      }
      try (OutputStream stream = exchange.getResponseBody()) {
        stream.write(out);
      }
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
  }

  @Test
  void initializeReturnsGatewayUrlAndReference() {
    reply(200, "{\"data\":{\"authorization_url\":\"https://pay.test/abc\",\"reference\":\"gw-ref\"}}");
    PaystackClient.InitializeResult result =
        client(2).initialize("a@b.test", 5000L, "NGN", "local-ref", Map.of("k", "v"), "corr-1");
    assertEquals("https://pay.test/abc", result.authorizationUrl());
    assertEquals("gw-ref", result.reference());
  }

  @Test
  void initializeFallsBackToLocalReference() {
    reply(200, "{\"data\":{\"authorization_url\":\"https://pay.test/abc\"}}");
    PaystackClient.InitializeResult result =
        client(2).initialize("a@b.test", 5000L, "NGN", "local-ref", null, "corr-2");
    assertEquals("local-ref", result.reference());
  }

  @Test
  void initializeRejectsBlankAuthorizationUrl() {
    reply(200, "{\"data\":{\"authorization_url\":\"\"}}");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> client(2).initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-3"));
  }

  @Test
  void initializeClientErrorIsValidationFailure() {
    reply(400, "{\"message\":\"bad request\"}");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> client(2).initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-4"));
  }

  @Test
  void initializeRetriesServerErrorThenSucceeds() {
    AtomicInteger calls = new AtomicInteger();
    RESPONDER.set(exchange -> {
      if (calls.incrementAndGet() == 1) {
        respond(exchange, 500, "");
      } else {
        respond(exchange, 200,
            "{\"data\":{\"authorization_url\":\"https://pay.test/ok\",\"reference\":\"r\"}}");
      }
    });
    assertEquals("https://pay.test/ok",
        client(2).initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-5")
            .authorizationUrl());
    assertEquals(2, calls.get());
  }

  @Test
  void initializeServerErrorExhaustsRetries() {
    REQUESTS.set(0);
    reply(500, "");
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client(2).initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-6"));
    assertEquals(2, REQUESTS.get());
  }

  @Test
  void initializeRetriesTooManyRequestsThenSucceeds() {
    AtomicInteger calls = new AtomicInteger();
    RESPONDER.set(exchange -> {
      if (calls.incrementAndGet() == 1) {
        respond(exchange, 429, "");
      } else {
        respond(exchange, 200,
            "{\"data\":{\"authorization_url\":\"https://pay.test/ok\",\"reference\":\"r\"}}");
      }
    });
    assertEquals("https://pay.test/ok",
        client(2).initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-7")
            .authorizationUrl());
  }

  @Test
  void initializeTooManyRequestsOnLastAttemptFails() {
    reply(429, "");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> client(1).initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-8"));
  }

  @Test
  void initializeTransportFailureIsRetryable() {
    PaystackClient client = client("http://127.0.0.1:1", "sk_test_only", 2);
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client.initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-9"));
  }

  @Test
  void initializeInterruptedBackoffIsRetryable() {
    reply(500, "");
    Thread.currentThread().interrupt();
    try {
      assertThrows(ErrorHandler.RetryableFaultException.class,
          () -> client(2).initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-10"));
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void verifyParsesSuccessfulPayment() {
    reply(200, "{\"data\":{\"status\":\"success\",\"amount\":5000,\"currency\":\"NGN\"}}");
    PaystackClient.Verification verification = client(2).verify("ref-1", "corr-11");
    assertTrue(verification.success());
    assertEquals(5000L, verification.amountMinor());
    assertEquals("NGN", verification.currency());
    assertTrue(verification.matches(5000L, "ngn"));
    assertFalse(verification.matches(5001L, "NGN"));
    assertFalse(verification.matches(5000L, "USD"));
  }

  @Test
  void verifyNonSuccessKeepsRecordPending() {
    reply(200, "{\"data\":{\"status\":\"failed\",\"amount\":5000,\"currency\":\"NGN\"}}");
    PaystackClient.Verification verification = client(2).verify("ref-2", "corr-12");
    assertFalse(verification.success());
    assertFalse(verification.matches(5000L, "NGN"));
  }

  @Test
  void verifyMissingDataUsesSafeDefaults() {
    reply(200, "{\"status\":true}");
    PaystackClient.Verification verification = client(2).verify("ref-3", "corr-13");
    assertFalse(verification.success());
    assertEquals(-1L, verification.amountMinor());
    assertEquals("", verification.currency());
  }

  @Test
  void malformedJsonIsRetryable() {
    reply(200, "not-json");
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client(1).verify("ref-4", "corr-14"));
  }

  @Test
  void unconfiguredBaseUrlIsRetryable() {
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client("", "sk_test_only", 1)
            .initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-15"));
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client("  ", "sk_test_only", 1).verify("ref", "corr-15"));
  }

  @Test
  void unconfiguredSecretKeyIsRetryable() {
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client(base(), "", 1)
            .initialize("a@b.test", 5000L, "NGN", "ref", Map.of(), "corr-16"));
  }

  @Test
  void nullConfigurationIsTreatedAsUnconfigured() {
    PaystackClient client = new PaystackClient(null, null, 0, 1, 0L, "", mapper);
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client.verify("ref", "corr-17"));
  }

  @Test
  void assignDedicatedAccountReturnsGatewayDetailsAndPostsCustomer() {
    AtomicReference<String> sent = new AtomicReference<>();
    RESPONDER.set(exchange -> {
      try {
        sent.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      } catch (IOException ex) {
        throw new UncheckedIOException(ex);
      }
      respond(exchange, 200, "{\"status\":true,\"data\":{\"account_number\":\"0123456789\","
          + "\"bank\":{\"name\":\"Wema Bank\"}}}");
    });
    PaystackClient.DedicatedAccount account =
        client(1).assignDedicatedAccount(customer(), "test-bank", "corr-18");
    assertEquals("0123456789", account.accountNumber());
    assertEquals("Wema Bank", account.bankName());
    assertTrue(sent.get().contains("\"preferred_bank\":\"test-bank\""));
    assertTrue(sent.get().contains("\"email\":\"member@example.test\""));
  }

  @Test
  void assignDedicatedAccountRejectsIncompleteData() {
    reply(200, "{\"data\":{\"account_number\":\"0123456789\"}}");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> client(1).assignDedicatedAccount(customer(), "test-bank", "corr-19"));
    reply(200, "{\"status\":true}");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> client(1).assignDedicatedAccount(customer(), "test-bank", "corr-20"));
  }

  @Test
  void assignDedicatedAccountClientErrorIsValidationFailure() {
    reply(400, "{\"message\":\"bad request\"}");
    assertThrows(ErrorHandler.ValidationFailedException.class,
        () -> client(1).assignDedicatedAccount(customer(), "test-bank", "corr-21"));
  }

  @Test
  void assignDedicatedAccountServerErrorIsRetryable() {
    reply(500, "");
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client(2).assignDedicatedAccount(customer(), "test-bank", "corr-22"));
  }

  @Test
  void assignDedicatedAccountUnconfiguredIsRetryable() {
    assertThrows(ErrorHandler.RetryableFaultException.class,
        () -> client("", "sk_test_only", 1)
            .assignDedicatedAccount(customer(), "test-bank", "corr-23"));
  }

  static PaystackClient.DedicatedCustomer customer() {
    return new PaystackClient.DedicatedCustomer("member@example.test", "Jane", "Doe",
        "+2348000000000", "NG");
  }
}
