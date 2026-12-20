package contrib.service;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Host allowlist for the Paystack gateway base. Paystack hosts and loopback
 * stubs keep the production rules. An explicitly listed stub host is allowed
 * only over http on port 8080.
 */
final class PaystackHostAllowlist {
  private static final int STUB_PORT = 8080;
  private final Set<String> stubHosts;

  PaystackHostAllowlist(String stubHosts) {
    this.stubHosts = Arrays.stream(Objects.requireNonNullElse(stubHosts, "").split(","))
        .map(String::trim)
        .filter(host -> !host.isEmpty())
        .map(host -> host.toLowerCase(Locale.ROOT))
        .collect(Collectors.toUnmodifiableSet());
  }

  boolean permits(URI base) {
    String host = base.getHost();
    String scheme = base.getScheme();
    boolean loopback = "127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host) || "::1".equals(host);
    boolean paystack = "api.paystack.co".equals(host) || (host != null && host.endsWith(".paystack.co"));
    boolean https = "https".equalsIgnoreCase(scheme) && (loopback || paystack);
    boolean http = "http".equalsIgnoreCase(scheme) && (loopback || isStub(host, base.getPort()));
    return https || http;
  }

  private boolean isStub(String host, int port) {
    return host != null && port == STUB_PORT && stubHosts.contains(host.toLowerCase(Locale.ROOT));
  }
}
