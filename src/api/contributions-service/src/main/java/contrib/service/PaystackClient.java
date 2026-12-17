package contrib.service;

import contrib.config.ErrorHandler;
import contrib.config.ExceptionScrubber;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Paystack gateway client for checkout and dedicated virtual accounts. */
@Component
public class PaystackClient {
  private static final Logger LOG = LoggerFactory.getLogger(PaystackClient.class);  private final RestClient rest;
  private final ObjectMapper mapper;
  private final String baseUrl;
  private final String secretKey;
  private final int maxAttempts;
  private final long backoffMs;

  public PaystackClient(@Value("${paystack.base-url:}") String baseUrl,
      @Value("${paystack.secret-key:}") String secretKey,
      @Value("${paystack.timeout-ms:750}") int timeoutMs,
      @Value("${paystack.max-attempts:3}") int maxAttempts,
      @Value("${paystack.backoff-ms:200}") long backoffMs, ObjectMapper mapper) {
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
  public record InitializeResult(String authorizationUrl, String reference) {}
  public record Verification(boolean success, long amountMinor, String currency) {
    public boolean matches(long expectedAmountMinor, String expectedCurrency) {
      return success && amountMinor == expectedAmountMinor && currency.equalsIgnoreCase(expectedCurrency);
    }
  }
  public record DedicatedCustomer(String email, String firstName, String lastName, String phone, String country) {}
  public record DedicatedAccount(String accountNumber, String bankName, String accountName) {}
  /** Initializes one checkout: email, minor amount, currency, reference, metadata. */
  public InitializeResult initialize(String email, long amountMinor, String currency,
      String reference, Map<String, String> metadata, String correlationId) {
    Objects.requireNonNull(email, "email");
    Objects.requireNonNull(currency, "currency");
    Objects.requireNonNull(reference, "reference");
    requireGateway(correlationId);
    Map<String, Object> body = Map.of("email", email, "amount", amountMinor, "currency", currency,
        "reference", reference, "metadata", Objects.requireNonNullElse(metadata, Map.of()));
    JsonNode data = call("POST", uri("/transaction/initialize"), body, correlationId).path("data");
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
    JsonNode data = call("GET", uri("/transaction/verify/{reference}", reference), null, correlationId).path("data");
    boolean success = "success".equalsIgnoreCase(data.path("status").asText(""));
    LOG.info("code=PAYSTACK_VERIFIED correlation={}", safe(correlationId));
    return new Verification(success, data.path("amount").asLong(-1L), data.path("currency").asText(""));
  }

  /** Assigns one dedicated virtual account; rejection is a validation failure. */
  public DedicatedAccount assignDedicatedAccount(DedicatedCustomer customer,
      String preferredBank, String correlationId) {
    Objects.requireNonNull(customer, "customer");
    requireGateway(correlationId);
    Map<String, Object> body = Map.of("email", customer.email(), "first_name", customer.firstName(),
        "last_name", customer.lastName(), "phone", customer.phone(), "preferred_bank", preferredBank, "country", customer.country());
    JsonNode data = call("POST", uri("/dedicated_account/assign"), body, correlationId).path("data");
    String number = data.path("account_number").asText("");
    String bank = data.path("bank").path("name").asText("");
    if (number.isBlank() || bank.isBlank()) {
      LOG.warn("code=PAYSTACK_DVA_REJECTED correlation={}", safe(correlationId));
      throw new ErrorHandler.ValidationFailedException("gateway");
    }
    LOG.info("code=PAYSTACK_DVA_ASSIGNED correlation={}", safe(correlationId));
    return new DedicatedAccount(number, bank, data.path("account_name").asText(""));
  }

  /** Builds a gateway URI; template variables encode as single segment values. */
  URI uri(String template, Object... variables) {
    URI base = gatewayBase();
    String path = template;
    for (Object variable : variables) {
      int open = path.indexOf('{');
      path = path.substring(0, open)
          + UriUtils.encodePathSegment(String.valueOf(variable), StandardCharsets.UTF_8)
          + path.substring(path.indexOf('}', open) + 1);
    }
    return UriComponentsBuilder.fromUri(base).path(path).build(true).toUri();
  }

  /** Parses and allowlists the configured gateway base. */
  private URI gatewayBase() {
    URI base;
    try {
      base = URI.create(baseUrl);
    } catch (IllegalArgumentException ex) {
      LOG.warn("code=PAYSTACK_BASE_URL_REJECTED correlation=unknown");
      throw new ErrorHandler.RetryableFaultException();
    }
    assertAllowlisted(base);
    return base;
  }

  /** Rejects non-https bases except loopback stubs; rejects non-Paystack hosts. */
  private void assertAllowlisted(URI base) {
    String host = base.getHost();
    boolean loopback = "127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host) || "::1".equals(host);
    boolean allowed = loopback || "api.paystack.co".equals(host) || (host != null && host.endsWith(".paystack.co"));
    String scheme = base.getScheme();
    if (!allowed || !("https".equalsIgnoreCase(scheme) || ("http".equalsIgnoreCase(scheme) && loopback))) {
      LOG.warn("code=PAYSTACK_BASE_URL_REJECTED correlation=unknown");
      throw new ErrorHandler.RetryableFaultException();
    }
  }

  private JsonNode call(String method, URI url, Object body, String correlationId) {
    int attempts = Math.max(1, maxAttempts);
    for (int attempt = 1;; attempt++) {
      try {
        return attempt(method, url, body);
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

  private JsonNode attempt(String method, URI url, Object body) {
    if ("POST".equals(method)) {
      return parse(rest.post().uri(url).header("Authorization", "Bearer " + secretKey).body(body).retrieve().body(String.class));
    }
    return parse(rest.get().uri(url).header("Authorization", "Bearer " + secretKey).retrieve().body(String.class));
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

  private static String safe(String id) { return ExceptionScrubber.safeCorrelationId(id); }
}
