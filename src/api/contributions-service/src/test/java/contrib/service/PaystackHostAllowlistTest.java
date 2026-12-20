package contrib.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import org.junit.jupiter.api.Test;

// Paystack host allowlist: production rules stay strict; stub hosts need explicit opt-in.
class PaystackHostAllowlistTest {

  @Test
  void unsetAllowlistRejectsStubHost() {
    PaystackHostAllowlist allowlist = new PaystackHostAllowlist("");
    assertFalse(allowlist.permits(URI.create("http://paystack-stub:8080")));
  }

  @Test
  void configuredStubHostIsAllowedOverHttpOnPort8080() {
    PaystackHostAllowlist allowlist = new PaystackHostAllowlist(" paystack-stub ");
    assertTrue(allowlist.permits(URI.create("http://paystack-stub:8080")));
  }

  @Test
  void configuredStubHostDoesNotAllowOtherHosts() {
    PaystackHostAllowlist allowlist = new PaystackHostAllowlist("paystack-stub");
    assertFalse(allowlist.permits(URI.create("http://evil.example:8080")));
    assertFalse(allowlist.permits(URI.create("https://evil.example")));
  }

  @Test
  void stubAllowlistDoesNotRelaxNonLoopbackHttp() {
    PaystackHostAllowlist allowlist = new PaystackHostAllowlist("paystack-stub");
    assertFalse(allowlist.permits(URI.create("http://example.com")));
    assertFalse(allowlist.permits(URI.create("http://example.com:8080")));
    assertFalse(allowlist.permits(URI.create("http://api.paystack.co")));
    assertFalse(allowlist.permits(URI.create("http:/no-host")));
  }

  @Test
  void stubHostIsLimitedToHttpPort8080() {
    PaystackHostAllowlist allowlist = new PaystackHostAllowlist("paystack-stub");
    assertFalse(allowlist.permits(URI.create("https://paystack-stub:8080")));
    assertFalse(allowlist.permits(URI.create("http://paystack-stub:9090")));
    assertFalse(allowlist.permits(URI.create("http://paystack-stub")));
  }

  @Test
  void productionHostsAndLoopbackKeepCurrentRules() {
    PaystackHostAllowlist allowlist = new PaystackHostAllowlist("");
    assertTrue(allowlist.permits(URI.create("https://api.paystack.co")));
    assertTrue(allowlist.permits(URI.create("https://sub.paystack.co")));
    assertTrue(allowlist.permits(URI.create("https://127.0.0.1:9")));
    assertTrue(allowlist.permits(URI.create("http://127.0.0.1:9")));
    assertTrue(allowlist.permits(URI.create("http://localhost:9")));
    assertFalse(allowlist.permits(URI.create("ftp://api.paystack.co")));
    assertFalse(allowlist.permits(URI.create("mailto:member@example.test")));
  }

  @Test
  void multipleHostsAndCaseAreNormalized() {
    PaystackHostAllowlist allowlist = new PaystackHostAllowlist(" other-host , PAYSTACK-STUB ");
    assertTrue(allowlist.permits(URI.create("http://paystack-stub:8080")));
    assertTrue(allowlist.permits(URI.create("http://other-host:8080")));
    assertFalse(allowlist.permits(URI.create("http://third-host:8080")));
  }

  @Test
  void nullAllowlistBehavesLikeEmpty() {
    PaystackHostAllowlist allowlist = new PaystackHostAllowlist(null);
    assertFalse(allowlist.permits(URI.create("http://paystack-stub:8080")));
  }
}
