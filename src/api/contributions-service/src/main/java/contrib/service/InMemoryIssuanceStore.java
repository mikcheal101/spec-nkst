package contrib.service;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

/** In-memory issuance store: one process, atomic claim-or-existing per reference. */
public final class InMemoryIssuanceStore implements VirtualAccountService.IssuanceStore {

  private final ConcurrentMap<String, VirtualAccountService.Issuance> issuances =
      new ConcurrentHashMap<>();

  @Override
  public Optional<VirtualAccountService.Issuance> find(String reference) {
    return Optional.ofNullable(issuances.get(reference));
  }

  @Override
  public VirtualAccountService.Issuance claim(String reference,
      Supplier<VirtualAccountService.Issuance> issued) {
    return issuances.computeIfAbsent(reference, key -> Objects.requireNonNull(issued.get()));
  }

  @Override
  public void remove(String reference) {
    issuances.remove(reference);
  }
}
