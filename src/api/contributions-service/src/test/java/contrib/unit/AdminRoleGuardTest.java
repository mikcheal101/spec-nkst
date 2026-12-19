package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.config.ErrorHandler;
import contrib.controller.CallerBinding;
import contrib.security.SuperAdminGrantStore;
import contrib.service.AdminRoleGuard;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Admin gate: the contract-test token seam is ignored unless enabled.
class AdminRoleGuardTest {

  private final AdminRoleGuard guard =
      new AdminRoleGuard(new SuperAdminGrantStore(Set.of()));

  @BeforeEach
  @AfterEach
  void closeSeam() {
    CallerBinding.setTestTokensEnabled(false);
  }

  @Test
  void testTokenIgnoredWhenGateOff() {
    assertThrows(ErrorHandler.NoIdentityException.class,
        () -> guard.resolve(null, "Bearer test-super-admin-token"));
  }

  @Test
  void testTokenResolvesWhenGateOn() {
    CallerBinding.setTestTokensEnabled(true);

    AdminRoleGuard.CallerContext context =
        guard.resolve(null, "Bearer test-super-admin-token");

    assertEquals("root-1", context.caller().subject());
    assertTrue(context.roles().contains("super-admin"));
    assertEquals("root-1", guard.requireAdmin(context));
  }
}
