package contrib.config;

import contrib.service.InMemoryIssuanceStore;
import contrib.service.VirtualAccountService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the shared virtual-account issuance store.
 * The default is the in-memory atomic claim store: one process,
 * atomic claim-or-existing per reference. Operators override with
 * their own IssuanceStore bean for a shared backend.
 */
@Configuration
public class VirtualAccountIssuanceConfig {

  /**
   * Creates the default issuance store when none is defined.
   * @return the in-memory issuance store, never null
   */
  @Bean
  @ConditionalOnMissingBean(VirtualAccountService.IssuanceStore.class)
  public VirtualAccountService.IssuanceStore issuanceStore() {
    return new InMemoryIssuanceStore();
  }
}
