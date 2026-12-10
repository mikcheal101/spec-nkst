package ledger.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Set;
import ledger.config.ErrorHandler;
import ledger.service.SuperAdminGrantStore;
import ledger.service.SuperAdminGrantStore.SuperAdminGrant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Unit test for the FR-027 super-admin grant decision table.
// It proves requireGrant fails closed on every deny row and passes
// only when the grant is intact and the requested churches are in scope.
class SuperAdminGrantStoreTest {

  private static final String ADMIN = "admin-1";

  private static final String OTHER_ADMIN = "admin-2";

  private static final Set<String> CHURCHES = Set.of("church-a", "church-b");

  private static final String PURPOSE = "fraud-investigation-7";

  private SuperAdminGrantStore store;

  private LocalDate today() {
    return LocalDate.now(ZoneOffset.UTC);
  }

  private SuperAdminGrant grant(String admin, Set<String> churches, String purpose,
      LocalDate expiry, boolean revoked, String issuer) {
    return new SuperAdminGrant(admin, churches, purpose, expiry, revoked, issuer);
  }

  private SuperAdminGrant validGrant() {
    return grant(ADMIN, CHURCHES, PURPOSE, today().plusDays(1), false,
        SuperAdminGrantStore.GRANT_ISSUER);
  }

  @BeforeEach
  void setUp() {
    store = new SuperAdminGrantStore();
  }

  @Test
  void validGrantPasses() {
    store.issueGrant(validGrant());

    SuperAdminGrant result = store.requireGrant(ADMIN, Set.of("church-a"));

    assertEquals(ADMIN, result.superAdminId());
  }

  @Test
  void missingGrantDenies() {
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant(ADMIN, Set.of("church-a")));
  }

  @Test
  void expiredDenies() {
    store.issueGrant(grant(ADMIN, CHURCHES, PURPOSE, today().minusDays(1), false,
        SuperAdminGrantStore.GRANT_ISSUER));

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant(ADMIN, Set.of("church-a")));
  }

  @Test
  void revokedDenies() {
    store.issueGrant(grant(ADMIN, CHURCHES, PURPOSE, today().plusDays(1), true,
        SuperAdminGrantStore.GRANT_ISSUER));

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant(ADMIN, Set.of("church-a")));
  }

  @Test
  void wrongSuperAdminDenies() {
    store.issueGrant(validGrant());

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant(OTHER_ADMIN, Set.of("church-a")));
  }

  @Test
  void churchOutsideSetDenies() {
    store.issueGrant(validGrant());

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant(ADMIN, Set.of("church-a", "church-outsider")));
  }

  @Test
  void blankPurposeDenies() {
    store.issueGrant(grant(ADMIN, CHURCHES, "   ", today().plusDays(1), false,
        SuperAdminGrantStore.GRANT_ISSUER));

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.requireGrant(ADMIN, Set.of("church-a")));
  }

  @Test
  void wrongIssuerDenies() {
    assertThrows(ErrorHandler.ScopeDeniedException.class, () -> store.issueGrant(
        grant(ADMIN, CHURCHES, PURPOSE, today().plusDays(1), false, "Mallam Someone Else")));
  }

  @Test
  void unexpiredBoundaryPasses() {
    store.issueGrant(grant(ADMIN, CHURCHES, PURPOSE, today(), false,
        SuperAdminGrantStore.GRANT_ISSUER));

    SuperAdminGrant result = store.requireGrant(ADMIN, CHURCHES);

    assertEquals(CHURCHES, result.churchIds());
  }

  @Test
  void reissueOverActiveGrantDenies() {
    store.issueGrant(validGrant());

    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> store.issueGrant(validGrant()));
  }

  @Test
  void revokeThenReissueWorks() {
    store.issueGrant(validGrant());
    store.revoke(ADMIN);
    store.issueGrant(validGrant());

    SuperAdminGrant result = store.requireGrant(ADMIN, Set.of("church-a"));

    assertEquals(ADMIN, result.superAdminId());
  }

  @Test
  void expiredGrantAllowsReissue() {
    store.issueGrant(grant(ADMIN, CHURCHES, PURPOSE, today().minusDays(1), false,
        SuperAdminGrantStore.GRANT_ISSUER));
    store.issueGrant(validGrant());

    SuperAdminGrant result = store.requireGrant(ADMIN, Set.of("church-b"));

    assertEquals(CHURCHES, result.churchIds());
  }

  @Test
  void revokeMissingGrantDenies() {
    assertThrows(ErrorHandler.ScopeDeniedException.class, () -> store.revoke(ADMIN));
  }
}
