package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import contrib.domain.PaymentReconciliation;
import contrib.domain.PaymentReconciliation.MatchResult;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.time.Instant;
import org.junit.jupiter.api.Test;

// Pure unit checks for reconciliation validation and receipt-time defaults.
class PaymentReconciliationTest {

  private static final Instant RECEIVED = Instant.parse("2026-12-10T10:00:00Z");

  private static PaymentReconciliation row(String reference, Instant receivedAt) {
    return new PaymentReconciliation(1L, 2L, reference, "evt-1",
        MatchResult.MATCHED, RECEIVED.plusSeconds(3600), receivedAt, RECEIVED.plusSeconds(5));
  }

  private static PaymentReconciliation bare() throws Exception {
    Constructor<PaymentReconciliation> constructor =
        PaymentReconciliation.class.getDeclaredConstructor();
    constructor.setAccessible(true);
    return constructor.newInstance();
  }

  private static void invoke(Object target, String name) throws Exception {
    Method method = target.getClass().getDeclaredMethod(name);
    method.setAccessible(true);
    method.invoke(target);
  }

  @Test
  void constructorStoresEveryField() {
    PaymentReconciliation saved = row("ref-1", RECEIVED);

    assertEquals(1L, saved.getChurchId());
    assertEquals(2L, saved.getContributionId());
    assertEquals("ref-1", saved.getGatewayReference());
    assertEquals("evt-1", saved.getGatewayEventId());
    assertEquals(MatchResult.MATCHED, saved.getMatchResult());
    assertEquals(RECEIVED.plusSeconds(3600), saved.getAccountExpiresAt());
    assertEquals(RECEIVED, saved.getReceivedAt());
    assertEquals(RECEIVED.plusSeconds(5), saved.getProcessedAt());
    assertNull(saved.getId());
    assertEquals(3, MatchResult.values().length);
  }

  @Test
  void optionalFieldsMayBeNull() {
    PaymentReconciliation saved = new PaymentReconciliation(1L, null, "ref-1",
        "evt-1", MatchResult.UNMATCHED, null, RECEIVED, null);

    assertNull(saved.getContributionId());
    assertNull(saved.getAccountExpiresAt());
    assertNull(saved.getProcessedAt());
  }

  @Test
  void constructorRejectsMissingRequiredFields() {
    assertThrows(NullPointerException.class,
        () -> new PaymentReconciliation(null, 2L, "ref-1", "evt-1",
            MatchResult.MATCHED, null, RECEIVED, null));
    assertThrows(NullPointerException.class,
        () -> new PaymentReconciliation(1L, 2L, null, "evt-1",
            MatchResult.MATCHED, null, RECEIVED, null));
    assertThrows(NullPointerException.class,
        () -> new PaymentReconciliation(1L, 2L, "ref-1", null,
            MatchResult.MATCHED, null, RECEIVED, null));
    assertThrows(NullPointerException.class,
        () -> new PaymentReconciliation(1L, 2L, "ref-1", "evt-1",
            null, null, RECEIVED, null));
    assertThrows(NullPointerException.class,
        () -> new PaymentReconciliation(1L, 2L, "ref-1", "evt-1",
            MatchResult.MATCHED, null, null, null));
  }

  @Test
  void gatewayReferenceCharsetAndLengthEnforced() {
    for (String valid : new String[] {"ref-1", "PAY-2024.001=STABLE-9.A", "a",
        "x".repeat(128)}) {
      assertEquals(valid, row(valid, RECEIVED).getGatewayReference());
    }
    for (String invalid : new String[] {"", "ref 1", "ref_1", "ref!", "ref/1", "réf",
        "x".repeat(129)}) {
      assertThrows(IllegalArgumentException.class, () -> row(invalid, RECEIVED), invalid);
    }
  }

  @Test
  void ensureDefaultsFillsReceiptTimeOnly() throws Exception {
    PaymentReconciliation bare = bare();
    assertNull(bare.getReceivedAt());
    invoke(bare, "ensureDefaults");
    assertNotNull(bare.getReceivedAt());

    PaymentReconciliation saved = row("ref-1", RECEIVED);
    invoke(saved, "ensureDefaults");
    assertSame(RECEIVED, saved.getReceivedAt());
  }
}
