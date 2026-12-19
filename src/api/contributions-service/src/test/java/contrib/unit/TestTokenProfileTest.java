package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.config.ErrorHandler;
import contrib.controller.CallerBinding;
import java.security.Principal;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.NestedExceptionUtils;

// Profile gate for the contract-test token seam. Tokens resolve only when
// contrib.auth.test-tokens-enabled is true; otherwise unknown tokens fail
// closed with 401 while verified principals still bind. No Spring context
// boots except the isolated runner for the conditional check.
class TestTokenProfileTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(CallerBinding.TestTokens.class,
          CallerBinding.ProductionTokenGuard.class));

  @BeforeEach
  void gateOff() {
    CallerBinding.setTestTokensEnabled(false);
  }

  @AfterEach
  void gateOffAfter() {
    CallerBinding.setTestTokensEnabled(false);
  }

  @Test
  void gateOff_unknownTokensFailClosedWith401() {
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> CallerBinding.caller(null, "Bearer test-member-token"));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> CallerBinding.caller(null, "test-admin-token"));
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> CallerBinding.caller(null, "Bearer unknown-token"));
    assertFalse(CallerBinding.isTestTokensEnabled());
  }

  @Test
  void gateOff_verifiedPrincipalStillBinds() {
    Principal principal = () -> "member-9";

    assertEquals("member-9",
        CallerBinding.caller(principal, "Bearer test-member-token").subject());
  }

  @Test
  void gateOn_contractTokensResolve() {
    CallerBinding.setTestTokensEnabled(true);

    assertEquals("member-1", CallerBinding.caller(null, "test-member-token").subject());
    assertEquals("admin-1",
        CallerBinding.caller(null, "Bearer test-admin-token").subject());
    assertEquals("root-1",
        CallerBinding.caller(null, "bearer   test-super-admin-token  ").subject());
    assertTrue(CallerBinding.caller(null, "test-super-admin-token").churchIds().isEmpty());
    assertTrue(CallerBinding.isTestTokensEnabled());
  }

  @Test
  void gateOn_unknownTokenFallsBackToVerifiedPrincipal() {
    CallerBinding.setTestTokensEnabled(true);
    Principal principal = () -> "member-2";

    assertEquals("member-2",
        CallerBinding.caller(principal, "Bearer unknown-token").subject());
  }

  @Test
  void springPropertyTrueWithoutProfile_leavesGateOff() {
    runner.withPropertyValues("contrib.auth.test-tokens-enabled=true")
        .run(context -> assertFalse(CallerBinding.isTestTokensEnabled()));
  }

  @Test
  void springPropertyTrueUnderTestProfile_enablesGate() {
    runner.withPropertyValues("contrib.auth.test-tokens-enabled=true")
        .withInitializer(context -> context.getEnvironment().setActiveProfiles("test"))
        .run(context -> assertTrue(CallerBinding.isTestTokensEnabled()));
  }

  @Test
  void springPropertyTrueUnderE2eProfile_enablesGate() {
    runner.withPropertyValues("contrib.auth.test-tokens-enabled=true")
        .withInitializer(context -> context.getEnvironment().setActiveProfiles("e2e"))
        .run(context -> assertTrue(CallerBinding.isTestTokensEnabled()));
  }

  @Test
  void springPropertyTrueUnderUnrelatedProfile_leavesGateOff() {
    runner.withPropertyValues("contrib.auth.test-tokens-enabled=true")
        .withInitializer(context -> context.getEnvironment().setActiveProfiles("staging"))
        .run(context -> assertFalse(CallerBinding.isTestTokensEnabled()));
  }

  @Test
  void springPropertyTrueUnderProdAndTestProfiles_failsStartup() {
    runner.withPropertyValues("contrib.auth.test-tokens-enabled=true")
        .withInitializer(context -> context.getEnvironment()
            .setActiveProfiles("test", "prod"))
        .run(context -> assertNotNull(context.getStartupFailure()));
  }

  @Test
  void springPropertyMissing_leavesGateOff() {
    runner.run(context -> assertFalse(CallerBinding.isTestTokensEnabled()));
  }

  @Test
  void springPropertyFalse_leavesGateOff() {
    runner.withPropertyValues("contrib.auth.test-tokens-enabled=false")
        .run(context -> assertFalse(CallerBinding.isTestTokensEnabled()));
  }

  @Test
  void springPropertyTrueUnderProdProfile_failsStartup() {
    runner.withPropertyValues("contrib.auth.test-tokens-enabled=true")
        .withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"))
        .run(context -> {
          assertNotNull(context.getStartupFailure());
          assertTrue(NestedExceptionUtils.getMostSpecificCause(context.getStartupFailure())
              .getMessage().contains("forbidden"));
          assertFalse(CallerBinding.isTestTokensEnabled());
        });
  }

  @Test
  void springPropertyTrueUnderProductionProfile_failsStartup() {
    runner.withPropertyValues("contrib.auth.test-tokens-enabled=true")
        .withInitializer(context -> context.getEnvironment().setActiveProfiles("production"))
        .run(context -> assertNotNull(context.getStartupFailure()));
  }

  @Test
  void springPropertyFalseUnderProdProfile_staysClosed() {
    runner.withPropertyValues("contrib.auth.test-tokens-enabled=false")
        .withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"))
        .run(context -> {
          assertNull(context.getStartupFailure());
          assertFalse(CallerBinding.isTestTokensEnabled());
        });
  }

  @Test
  void gateOn_memberChurchScopeStillResolves() {
    CallerBinding.setTestTokensEnabled(true);

    assertEquals(Set.of("1"), CallerBinding.caller(null, "test-member-token").churchIds());
  }
}
