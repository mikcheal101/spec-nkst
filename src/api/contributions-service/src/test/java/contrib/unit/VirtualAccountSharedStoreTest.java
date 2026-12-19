package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import contrib.service.VirtualAccountService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

// Issuance persistence: shared store dedupes two instances; failures reach metrics.
class VirtualAccountSharedStoreTest {

  static final class MapStore implements VirtualAccountService.IssuanceStore {
    private final ConcurrentMap<String, VirtualAccountService.Issuance> map =
        new ConcurrentHashMap<>();

    @Override
    public Optional<VirtualAccountService.Issuance> find(String reference) {
      return Optional.ofNullable(map.get(reference));
    }

    @Override
    public VirtualAccountService.Issuance claim(String reference,
        Supplier<VirtualAccountService.Issuance> issued) {
      return map.computeIfAbsent(reference, key -> Objects.requireNonNull(issued.get()));
    }

    @Override
    public void remove(String reference) {
      map.remove(reference);
    }
  }

  private static VirtualAccountService.VirtualAccount account(String reference) {
    return new VirtualAccountService.VirtualAccount("0123456789", "Example Bank",
        5000L, "NGN", reference, 11L);
  }

  @Test
  void twoInstancesSharingOneStoreMakeOneGatewayRequest() {
    AtomicInteger calls = new AtomicInteger();
    VirtualAccountService.Gateway gateway = (churchId, contributionId, amountMinor,
        currency, reference) -> {
      calls.incrementAndGet();
      return account(reference);
    };
    MapStore store = new MapStore();
    VirtualAccountService first = new VirtualAccountService(gateway, store);
    VirtualAccountService second = new VirtualAccountService(gateway, store);

    VirtualAccountService.VirtualAccount replay =
        second.issue(7L, 11L, 5000L, "NGN", "shared-ref");

    assertEquals(account("shared-ref"), first.issue(7L, 11L, 5000L, "NGN", "shared-ref"));
    assertEquals(account("shared-ref"), replay);
    assertEquals(1, calls.get());
  }

  @Test
  void concurrentClaimsOnOneStoreMakeOneGatewayRequest() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    VirtualAccountService.Gateway gateway = (churchId, contributionId, amountMinor,
        currency, reference) -> {
      calls.incrementAndGet();
      try {
        Thread.sleep(50);
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
      }
      return account(reference);
    };
    MapStore store = new MapStore();
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    try {
      Future<?> first = pool.submit(() -> {
        ready.countDown();
        new VirtualAccountService(gateway, store).issue(7L, 11L, 5000L, "NGN", "race-ref");
      });
      Future<?> second = pool.submit(() -> {
        ready.countDown();
        new VirtualAccountService(gateway, store).issue(7L, 11L, 5000L, "NGN", "race-ref");
      });
      first.get();
      second.get();
    } finally {
      pool.shutdownNow();
    }
    assertEquals(1, calls.get());
  }

  @Test
  void prePopulatedStoreMakesNoGatewayRequest() {
    VirtualAccountService.Gateway gateway = mock(VirtualAccountService.Gateway.class);
    when(gateway.supports("NGN")).thenReturn(true);
    MapStore store = new MapStore();
    store.claim("known-ref", () -> new VirtualAccountService.Issuance(account("known-ref"),
        java.time.Instant.now().plusSeconds(60)));

    VirtualAccountService.VirtualAccount replay =
        new VirtualAccountService(gateway, store).issue(7L, 11L, 5000L, "NGN", "known-ref");

    assertEquals(account("known-ref"), replay);
    verify(gateway, never()).request(any(), any(), anyLong(), any(), any());
  }

  @Test
  void releaseFailuresReachMetricsWithRetry() {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    VirtualAccountService.Gateway gateway = mock(VirtualAccountService.Gateway.class);
    org.mockito.Mockito.doThrow(new IllegalStateException("gateway down"))
        .when(gateway).deactivate("ref-1");
    VirtualAccountService accounts =
        new VirtualAccountService(gateway, new MapStore(), registry);

    accounts.release("ref-1");

    verify(gateway, times(VirtualAccountService.RELEASE_ATTEMPTS)).deactivate("ref-1");
    assertEquals((double) VirtualAccountService.RELEASE_ATTEMPTS,
        registry.get("contrib.virtual_account.deactivate_failures").counter().count());
  }

  @Test
  void successfulDeactivateRecordsNoFailureCount() {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    VirtualAccountService.Gateway gateway = mock(VirtualAccountService.Gateway.class);
    VirtualAccountService accounts =
        new VirtualAccountService(gateway, new MapStore(), registry);

    accounts.deactivate("ref-1");

    verify(gateway).deactivate("ref-1");
    assertEquals(0.0,
        registry.get("contrib.virtual_account.deactivate_failures").counter().count());
  }

  @Test
  void nullStoreAndGatewayAreRejected() {
    VirtualAccountService.Gateway gateway = mock(VirtualAccountService.Gateway.class);
    assertThrows(NullPointerException.class,
        () -> new VirtualAccountService(gateway, null));
    assertThrows(NullPointerException.class,
        () -> new VirtualAccountService(null, new MapStore()));
  }

  @Test
  void issueNullsAreRejected() {
    VirtualAccountService accounts =
        new VirtualAccountService(mock(VirtualAccountService.Gateway.class), new MapStore());
    assertThrows(NullPointerException.class,
        () -> accounts.issue(null, 11L, 5000L, "NGN", "ref-1"));
    assertThrows(NullPointerException.class,
        () -> accounts.issue(7L, 11L, 5000L, "NGN", null));
  }
}
