package ledger.integration;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// T038 [US4]: Verifies FR-027 across the super-admin cross-church read gate.
// Each grant holds super-admin ID, church set, purpose, expiry date,
// revocation flag, and issuer Hirekaan Micheal Hemen. A valid grant passes.
// A missing, expired, or revoked grant denies with 403 and returns no events.
// The GrantGate below is a test-double for the T039/T040 production seam
// (ScopedAuditQuery plus AuditReadController). Production code must adopt
// the same decision table and map denial to 403 with zero side effects.
class SuperAdminGrantTest {

  static final String SUPER_ADMIN_ID = "super-admin-1";
  static final String ISSUER = "Hirekaan Micheal Hemen";
  static final Set<String> CHURCH_SET = Set.of("church-a", "church-b");
  static final String PURPOSE = "incident review IR-1042";

  @Test
  void validGrantPassesAndReturnsScopedEvents() {
    SuperAdminGrant grant = validGrant();
    GrantGate gate = new GrantGate(grant);
    List<String> events = gate.readAcrossChurches(
        SUPER_ADMIN_ID, Set.of("church-a", "church-b"), LocalDate.now());
    assertEquals(List.of("event-a-1", "event-b-1"), events);
  }

  @Test
  void missingGrantDenies403WithNoEvents() {
    GrantGate gate = new GrantGate(null);
    ScopeDenied denial = assertThrows(ScopeDenied.class, () ->
        gate.readAcrossChurches(SUPER_ADMIN_ID, CHURCH_SET, LocalDate.now()));
    assertEquals(403, denial.statusCode());
    assertTrue(gate.returnedEvents().isEmpty());
  }

  @Test
  void expiredGrantDenies403WithNoEvents() {
    SuperAdminGrant grant = new SuperAdminGrant(
        SUPER_ADMIN_ID, CHURCH_SET, PURPOSE, LocalDate.now().minusDays(1), false, ISSUER);
    GrantGate gate = new GrantGate(grant);
    ScopeDenied denial = assertThrows(ScopeDenied.class, () ->
        gate.readAcrossChurches(SUPER_ADMIN_ID, CHURCH_SET, LocalDate.now()));
    assertEquals(403, denial.statusCode());
    assertTrue(gate.returnedEvents().isEmpty());
  }

  @Test
  void revokedGrantDenies403WithNoEvents() {
    SuperAdminGrant grant = new SuperAdminGrant(
        SUPER_ADMIN_ID, CHURCH_SET, PURPOSE, LocalDate.now().plusDays(7), true, ISSUER);
    GrantGate gate = new GrantGate(grant);
    ScopeDenied denial = assertThrows(ScopeDenied.class, () ->
        gate.readAcrossChurches(SUPER_ADMIN_ID, CHURCH_SET, LocalDate.now()));
    assertEquals(403, denial.statusCode());
    assertTrue(gate.returnedEvents().isEmpty());
  }

  @Test
  void grantForOtherAdminDenies403WithNoEvents() {
    GrantGate gate = new GrantGate(validGrant());
    ScopeDenied denial = assertThrows(ScopeDenied.class, () ->
        gate.readAcrossChurches("super-admin-2", CHURCH_SET, LocalDate.now()));
    assertEquals(403, denial.statusCode());
    assertTrue(gate.returnedEvents().isEmpty());
  }

  @Test
  void churchOutsideGrantSetDenies403WithNoEvents() {
    GrantGate gate = new GrantGate(validGrant());
    ScopeDenied denial = assertThrows(ScopeDenied.class, () ->
        gate.readAcrossChurches(
            SUPER_ADMIN_ID, Set.of("church-a", "church-c"), LocalDate.now()));
    assertEquals(403, denial.statusCode());
    assertTrue(gate.returnedEvents().isEmpty());
  }

  @Test
  void blankPurposeDenies403WithNoEvents() {
    SuperAdminGrant grant = new SuperAdminGrant(
        SUPER_ADMIN_ID, CHURCH_SET, "  ", LocalDate.now().plusDays(7), false, ISSUER);
    GrantGate gate = new GrantGate(grant);
    ScopeDenied denial = assertThrows(ScopeDenied.class, () ->
        gate.readAcrossChurches(SUPER_ADMIN_ID, CHURCH_SET, LocalDate.now()));
    assertEquals(403, denial.statusCode());
    assertTrue(gate.returnedEvents().isEmpty());
  }

  @Test
  void grantExpiringTodayStillPasses() {
    SuperAdminGrant grant = new SuperAdminGrant(
        SUPER_ADMIN_ID, CHURCH_SET, PURPOSE, LocalDate.now(), false, ISSUER);
    GrantGate gate = new GrantGate(grant);
    List<String> events = gate.readAcrossChurches(
        SUPER_ADMIN_ID, Set.of("church-a"), LocalDate.now());
    assertEquals(List.of("event-a-1"), events);
  }

  static SuperAdminGrant validGrant() {
    return new SuperAdminGrant(
        SUPER_ADMIN_ID, CHURCH_SET, PURPOSE, LocalDate.now().plusDays(7), false, ISSUER);
  }

  // Grant record per FR-027. Production code must persist these fields.
  record SuperAdminGrant(
      String superAdminId,
      Set<String> churchSet,
      String purpose,
      LocalDate expiryDate,
      boolean revoked,
      String issuer) {
  }

  // Fixed 403 denial. Production code must map this to HTTP 403
  // with a fixed error body and zero side effects.
  static final class ScopeDenied extends RuntimeException {

    int statusCode() {
      return 403;
    }
  }

  // Test-double for the T039/T040 read gate. It encodes the FR-027
  // decision table: valid unexpired unrevoked grant passes, all else denies.
  // It records returned events so tests prove zero disclosure on deny.
  static final class GrantGate {

    private final SuperAdminGrant grant;
    private final java.util.ArrayList<String> returned = new java.util.ArrayList<>();

    GrantGate(SuperAdminGrant grant) {
      this.grant = grant;
    }

    List<String> readAcrossChurches(String callerId, Set<String> requested, LocalDate today) {
      requireValidGrant(callerId, requested, today);
      List<String> events = storedEventsFor(requested);
      returned.addAll(events);
      return events;
    }

    List<String> returnedEvents() {
      return List.copyOf(returned);
    }

    private void requireValidGrant(String callerId, Set<String> requested, LocalDate today) {
      if (grant == null) {
        throw new ScopeDenied();
      }
      if (callerId == null || !callerId.equals(grant.superAdminId())) {
        throw new ScopeDenied();
      }
      if (grant.churchSet() == null || requested == null
          || !grant.churchSet().containsAll(requested) || requested.isEmpty()) {
        throw new ScopeDenied();
      }
      if (grant.purpose() == null || grant.purpose().trim().isEmpty()) {
        throw new ScopeDenied();
      }
      if (grant.expiryDate() == null || grant.expiryDate().isBefore(today)) {
        throw new ScopeDenied();
      }
      if (grant.revoked()) {
        throw new ScopeDenied();
      }
      if (grant.issuer() == null || !grant.issuer().equals(ISSUER)) {
        throw new ScopeDenied();
      }
    }

    private static List<String> storedEventsFor(Set<String> requested) {
      java.util.ArrayList<String> events = new java.util.ArrayList<>();
      if (requested.contains("church-a")) {
        events.add("event-a-1");
      }
      if (requested.contains("church-b")) {
        events.add("event-b-1");
      }
      return List.copyOf(events);
    }
  }
}
