package contrib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

// Gateway email fallback: a supplied address wins, otherwise a stable placeholder.
class ContributionEmailTest {

  @Test
  void keepsSuppliedEmail() {
    assertEquals("giver@example.test",
        ContributionService.gatewayEmail("  giver@example.test ", 901L, 7L));
  }

  @Test
  void derivesPlaceholderWhenMissing() {
    assertEquals("member-901@church-7.invalid",
        ContributionService.gatewayEmail(null, 901L, 7L));
    assertEquals("member-901@church-7.invalid",
        ContributionService.gatewayEmail("  ", 901L, 7L));
  }
}
