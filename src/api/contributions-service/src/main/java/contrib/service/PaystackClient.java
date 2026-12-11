package contrib.service;

import contrib.config.ErrorHandler;
import contrib.config.ExceptionScrubber;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Paystack gateway client for checkout and dedicated virtual accounts (T024, T062).
 * Calls the real {@code /transaction/initialize}, {@code /transaction/verify},
 * and {@code /dedicated_account/assign} paths against {@code paystack.base-url},
 * so JDK stub servers work with zero real secrets. Callers require
 * {@link Verification#matches} before fulfilment. Logs carry codes and
 * correlation only, never email, keys, amounts, or bodies.
 */
@Component
public class PaystackClient {

  private static final Logger LOG = LoggerFactory.getLogger(PaystackClient.class);
  private static final String INITIALIZE_PATH = "/transaction/initialize";
  private static final String VERIFY_PATH = "/transaction/verify/";
  private static final String ASSIGN_PATH = "/dedicated_account/assign";

  private final RestClient rest;
  private final ObjectMapper mapper;
  private final String baseUrl;
  private final String secretKey;
  private final int maxAttempts;
  private final long backoffMs;

  public PaystackClient(
      @Value("${paystack.base-url:}") String baseUrl,
      @Value("${paystack.secret-key:}") String secretKey,
      @Value("${paystack.timeout-ms:750}") int timeoutMs,
      @Value("${paystack.max-attempts:3}") int maxAttempts,
      @Value("${paystack.backoff-ms:200}") long backoffMs,
      ObjectMapper mapper) {
    this.baseUrl = Objects.requireNonNullElse(baseUrl, "").trim().replaceAll("/+$", "");
    this.secretKey = Objects.requireNonNullElse(secretKey, "");
    this.maxAttempts = maxAttempts;
    this.backoffMs = backoffMs;
    this.mapper = Objects.requireNonNull(mapper, "mapper");
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofMillis(Math.max(1, timeoutMs)));
    factory.setReadTimeout(Duration.ofMillis(Math.max(1, timeoutMs)));
    this.rest = RestClient.builder().requestFactory(factory).build();
  }

  /** Gateway authorization outcome for one initialize call. */
  public record InitializeResult(String authorizationUrl, String reference) {}
  /** Gateway verification outcome. Fulfil only when success and match hold. */
  public record Verification(boolean success, long amountMinor, String currency) {
    public boolean matches(long expectedAmountMinor, String expectedCurrency) {
      return success && amountMinor == expectedAmountMinor
          && currency.equalsIgnoreCase(expectedCurrency);
    }
  }
  /** Customer identity sent with one dedicated virtual account assignment. */
  public record DedicatedCustomer(String email, String firstName, String lastName,
      String phone, String country) {}
  /** Assigned dedicated virtual account: gateway number plus bank label. */
  public record DedicatedAccount(String accountNumber, String bankName) {}

  /** Initializes one checkout: email, minor amount, currency, reference, metadata. */
  public InitializeResult initialize(String email, long amountMinor, String currency,
      String reference, Map<String, String> metadata, String correlationId) {
    Objects.requireNonNull(email, "email");
    Objects.requireNonNull(currency, "currency");
    Objects.requireNonNull(reference, "reference");
    requireGateway(correlationId);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("email", email);
    body.put("amount", amountMinor);
    body.put("currency", currency);
    body.put("reference", reference);
    body.put("metadata", Objects.requireNonNullElse(metadata, Map.of()));
    JsonNode data = call("POST", INITIALIZE_PATH, body, correlationId).path("data");
    String url = data.path("authorization_url").asText("");
    String returned = data.path("reference").asText("");
    if (url.isBlank()) {
      LOG.warn("code=PAYSTACK_INITIALIZE_REJECTED correlation={}", safe(correlationId));
      throw new ErrorHandler.ValidationFailedException("gateway");
    }
    LOG.info("code=PAYSTACK_INITIALIZED correlation={}", safe(correlationId));
    return new InitializeResult(url, returned.isBlank() ? reference : returned);
  }

  /** Verifies one reference; a gateway non-success reports {@code success=false}. */
  public Verification verify(String reference, String correlationId) {
    Objects.requireNonNull(reference, "reference");
    requireGateway(correlationId);
    JsonNode data = call("GET", VERIFY_PATH + reference, null, correlationId).path("data");
    boolean success = "success".equalsIgnoreCase(data.path("status").asText(""));
    LOG.info("code=PAYSTACK_VERIFIED correlation={}", safe(correlationId));
    return new Verification(success, data.path("amount").asLong(-1L),
        data.path("currency").asText(""));
  }

  /** Assigns one dedicated virtual account; rejection is a validation failure. */
  public DedicatedAccount assignDedicatedAccount(DedicatedCustomer customer,
      String preferredBank, String correlationId) {
    Objects.requireNonNull(customer, "customer");
    requireGateway(correlationId);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("email", customer.email());
    body.put("first_name", customer.firstName());
    body.put("last_name", customer.lastName());
    body.put("phone", customer.phone());
    body.put("preferred_bank", preferredBank);
    body.put("country", customer.country());
    JsonNode data = call("POST", ASSIGN_PATH, body, correlationId).path("data");
    String number = data.path("account_number").asText("");
    String bank = data.path("bank").path("name").asText("");
    if (number.isBlank() || bank.isBlank()) {
      LOG.warn("code=PAYSTACK_DVA_REJECTED correlation={}", safe(correlationId));
      throw new ErrorHandler.ValidationFailedException("gateway");
    }
    LOG.info("code=PAYSTACK_DVA_ASSIGNED correlation={}", safe(correlationId));
    return new DedicatedAccount(number, bank);
  }

  private JsonNode call(String method, String path, Object body, String correlationId) {
    int attempts = Math.max(1, maxAttempts);
    for (int attempt = 1;; attempt++) {
      try {
        return attempt(method, path, body);
      } catch (HttpServerErrorException | ResourceAccessException ex) {
        if (attempt >= attempts) {
          ExceptionScrubber.logWarn(LOG, ex, correlationId);
          throw new ErrorHandler.RetryableFaultException();
        }
        sleepBeforeRetry(attempt, correlationId);
      } catch (HttpClientErrorException ex) {
        if (ex.getStatusCode().value() == 429 && attempt < attempts) {
          sleepBeforeRetry(attempt, correlationId);
          continue;
        }
        ExceptionScrubber.logWarn(LOG, ex, correlationId);
        throw new ErrorHandler.ValidationFailedException("gateway");
      }
    }
  }

  private JsonNode attempt(String method, String path, Object body) {
    if ("POST".equals(method)) {
      String raw = rest.post().uri(baseUrl + path)
          .header("Authorization", "Bearer " + secretKey)
          .body(body).retrieve().body(String.class);
      return parse(raw);
    }
    String raw = rest.get().uri(baseUrl + path)
        .header("Authorization", "Bearer " + secretKey)
        .retrieve().body(String.class);
    return parse(raw);
  }

  private JsonNode parse(String raw) {
    try {
      return mapper.readTree(raw);
    } catch (Exception ex) {
      throw new ErrorHandler.RetryableFaultException();
    }
  }

  private void sleepBeforeRetry(int attempt, String correlationId) {
    long delay = backoffMs * attempt + ThreadLocalRandom.current().nextLong(0, 100);
    try {
      Thread.sleep(Math.max(0, delay));
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      ExceptionScrubber.logWarn(LOG, ex, correlationId);
      throw new ErrorHandler.RetryableFaultException();
    }
  }

  private void requireGateway(String correlationId) {
    if (baseUrl.isBlank() || secretKey.isBlank()) {
      LOG.warn("code=PAYSTACK_NOT_CONFIGURED correlation={}", safe(correlationId));
      throw new ErrorHandler.RetryableFaultException();
    }
  }

  private static String safe(String correlationId) {
    return ExceptionScrubber.safeCorrelationId(correlationId);
  }
}
