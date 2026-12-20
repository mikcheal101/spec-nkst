package contrib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

// V2 DDL contract: money constraints, RESTRICT-only foreign keys, loose
// member reference, per-church webhook dedupe, and version columns.
class MigrationConstraintTest {

  static final String FILE = "/db/changelog/changes/002-contribution-scope.yaml";

  // Positive minor units only.
  @Test
  void amountMustBePositive() {
    assertTrue(sql().contains("chk_contrib_amount_positive"));
    assertTrue(sql().contains("amount_minor > 0"));
  }

  // Settlement currencies stay NGN or USD; crypto never reaches storage.
  @Test
  void currencyVocabulary() {
    assertTrue(sql().contains("chk_contrib_currency"));
    assertTrue(sql().contains("currency IN ('NGN', 'USD')"));
    assertTrue(!sql().contains("'GBP'"));
    assertTrue(!sql().contains("'BTC'"));
  }

  // Lifecycle, category kind, and match vocabularies match the enums.
  @Test
  void statusTypeMatchVocabularies() {
    assertTrue(sql().contains("status IN ('PENDING', 'SETTLED', 'REVERSED', 'FAILED')"));
    assertTrue(sql().contains("type IN ('TITHE', 'OFFERING', 'CUSTOM_OTHER')"));
    assertTrue(sql().contains("match_result IN ('MATCHED', 'MISMATCHED', 'UNMATCHED')"));
  }

  // Bounds stay non-negative and min stays below max.
  @Test
  void boundsSanity() {
    assertTrue(sql().contains("chk_category_bounds"));
    assertTrue(sql().contains("min_amount_minor <= max_amount_minor"));
    assertTrue(sql().contains("min_amount_minor >= 0"));
    assertTrue(sql().contains("max_amount_minor >= 0"));
  }

  // Money moves with RESTRICT only: deletes of categories or contributions
  // carrying money fail instead of cascading.
  @Test
  void fksRestrictMoney() {
    assertTrue(sql().contains("fk_contrib_category"));
    assertTrue(sql().contains("fk_recon_contribution"));
    assertTrue(sql().contains("ON DELETE RESTRICT"));
    assertTrue(sql().contains("ON UPDATE RESTRICT"));
    assertTrue(!sql().contains("CASCADE"));
    assertTrue(!sql().toLowerCase().contains("on delete set null"));
  }

  // Members live in another bounded context, so member_id carries no
  // foreign key. The application layer validates membership before insert.
  @Test
  void memberStaysLoose() {
    assertTrue(!sql().contains("FOREIGN KEY (member_id"));
    assertTrue(!sql().contains("FOREIGN KEY (`member_id`"));
    assertTrue(sql().contains("stays loose"));
  }

  // Webhook dedupe re-scopes per church with a fail-fast duplicate guard,
  // dropping the old global unique only after the guard passes.
  @Test
  void dedupeIsPerChurch() {
    assertTrue(sql().contains("UNIQUE (church_id, gateway_event_id, gateway_reference)"));
    assertTrue(sql().contains("uk_recon_church_webhook_dedupe"));
    assertTrue(sql().contains("DROP INDEX `uk_recon_webhook_dedupe`"));
    assertTrue(sql().contains("duplicate (church_id, gateway_event_id, gateway_reference)"));
  }

  // Optimistic locking columns back the @Version fields.
  @Test
  void versionColumns() {
    String body = sql();
    assertTrue(body.contains("ADD COLUMN `version` BIGINT NOT NULL DEFAULT 0"));
    assertTrue(body.contains("ON `contribution`"));
    assertTrue(body.contains("ON `payment_reconciliation`"));
  }

  // Every destructive apply (unique, foreign key) runs a fail-fast precheck.
  @Test
  void failFastPrechecks() {
    assertTrue(sql().contains("SQLSTATE '45000'"));
    assertThrows(IllegalStateException.class, () -> read("/db/changelog/changes/999-missing.yaml"));
  }

  static String sql() {
    return read(FILE);
  }

  static String read(String path) {
    try (InputStream in = MigrationConstraintTest.class.getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalStateException("missing migration " + path);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IllegalStateException ex) {
      throw ex;
    } catch (Exception ex) {
      throw new IllegalStateException("cannot read " + path, ex);
    }
  }
}
