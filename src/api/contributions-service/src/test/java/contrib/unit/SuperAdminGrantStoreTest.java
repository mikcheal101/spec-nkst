package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.security.SuperAdminGrantStore;
import contrib.security.SuperAdminGrantStore.GrantDeniedException;
import java.util.Set;
import org.junit.jupiter.api.Test;

// Super-admin grants: seeding, independent authority, and idempotent revoke.
class SuperAdminGrantStoreTest {

  @Test
  void seedsConfiguredAdminsAndSkipsBlanks() {
    SuperAdminGrantStore store = new SuperAdminGrantStore(Set.of("root", "  ops  ", "   "));
    assertTrue(store.isSuperAdmin("root"));
    assertTrue(store.isSuperAdmin(" ops "));
    assertFalse(store.isSuperAdmin("   "));
  }

  @Test
  void nullSeedsStartEmpty() {
    SuperAdminGrantStore store = new SuperAdminGrantStore(null);
    assertFalse(store.isSuperAdmin("root"));
  }

  @Test
  void grantedAdminCanGrantAnother() {
    SuperAdminGrantStore store = new SuperAdminGrantStore(Set.of("root"));
    store.grant(" helper ", " root ");
    assertTrue(store.isSuperAdmin("helper"));
  }

  @Test
  void selfGrantRejected() {
    SuperAdminGrantStore store = new SuperAdminGrantStore(Set.of("root"));
    GrantDeniedException denied =
        assertThrows(GrantDeniedException.class, () -> store.grant("root", "root"));
    assertEquals(403, denied.statusCode());
    assertEquals("access denied: super-admin grant required", denied.getMessage());
  }

  @Test
  void selfElevationRejectedAfterNormalization() {
    SuperAdminGrantStore store = new SuperAdminGrantStore(Set.of("root"));
    assertThrows(GrantDeniedException.class, () -> store.grant(" root ", "root"));
  }

  @Test
  void issuerWithoutGrantRejected() {
    SuperAdminGrantStore store = new SuperAdminGrantStore(Set.of("root"));
    assertThrows(GrantDeniedException.class, () -> store.grant("helper", "stranger"));
    assertFalse(store.isSuperAdmin("helper"));
  }

  @Test
  void blankSubjectOrIssuerRejected() {
    SuperAdminGrantStore store = new SuperAdminGrantStore(Set.of("root"));
    assertThrows(GrantDeniedException.class, () -> store.grant("", "root"));
    assertThrows(GrantDeniedException.class, () -> store.grant("helper", "  "));
    assertThrows(GrantDeniedException.class, () -> store.grant(null, "root"));
    assertThrows(GrantDeniedException.class, () -> store.grant("helper", null));
  }

  @Test
  void isSuperAdminRejectsBlankAndUnknown() {
    SuperAdminGrantStore store = new SuperAdminGrantStore(Set.of("root"));
    assertFalse(store.isSuperAdmin(null));
    assertFalse(store.isSuperAdmin(""));
    assertFalse(store.isSuperAdmin("  "));
    assertFalse(store.isSuperAdmin("stranger"));
    assertTrue(store.isSuperAdmin(" root "));
  }

  @Test
  void revokeRemovesGrantAndIsIdempotent() {
    SuperAdminGrantStore store = new SuperAdminGrantStore(Set.of("root"));
    store.revoke(" root ");
    assertFalse(store.isSuperAdmin("root"));
    assertDoesNotThrow(() -> store.revoke("root"));
    assertDoesNotThrow(() -> store.revoke("absent"));
    assertDoesNotThrow(() -> store.revoke(null));
    assertDoesNotThrow(() -> store.revoke("   "));
  }
}
