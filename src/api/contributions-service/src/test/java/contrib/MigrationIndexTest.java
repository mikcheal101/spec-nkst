package contrib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// V2 index contract: church-first composites for every hot lookup, with
// existence guards that count distinct index names (one row per indexed
// column, so raw row counts would over-count multi-column indexes).
class MigrationIndexTest {

  // Guards signal on COUNT(DISTINCT index_name); raw statistics row counts
  // never decide whether an index exists. Comment lines are prose, not checks.
  @Test
  void distinctIndexNameSignal() {
    String body = MigrationConstraintTest.sql();
    int guards = 0;
    for (String line : body.split("\n")) {
      String trimmed = line.trim();
      if (trimmed.startsWith("--") || !line.contains("information_schema.statistics")) {
        continue;
      }
      assertTrue(line.contains("COUNT(DISTINCT index_name)"), trimmed);
      guards++;
    }
    assertTrue(guards >= 5, "expected at least five guarded index applies");
  }

  // All five church-first composites exist with their exact column lists.
  @Test
  void allFiveCompositesExist() {
    String body = MigrationConstraintTest.sql();
    assertTrue(body.contains("idx_contrib_church_status"));
    assertTrue(body.contains("ON `contribution` (church_id, status)"));
    assertTrue(body.contains("idx_contrib_church_category"));
    assertTrue(body.contains("ON `contribution` (church_id, category_id)"));
    assertTrue(body.contains("idx_contrib_church_member"));
    assertTrue(body.contains("ON `contribution` (church_id, member_id)"));
    assertTrue(body.contains("idx_contrib_church_gwref"));
    assertTrue(body.contains("ON `contribution` (church_id, gateway_reference)"));
    assertTrue(body.contains("idx_recon_church_event"));
    assertTrue(body.contains("ON `payment_reconciliation` (church_id, gateway_event_id)"));
  }

  // Every composite leads with church_id so tenant isolation filters first.
  @Test
  void churchFirstInEveryComposite() {
    String body = MigrationConstraintTest.sql();
    int churchFirst = 0;
    for (String line : body.split("\n")) {
      String trimmed = line.trim();
      if (trimmed.startsWith("CREATE INDEX idx_")) {
        assertTrue(trimmed.contains("(church_id, "), trimmed);
        churchFirst++;
      }
    }
    assertEquals(5, churchFirst);
  }
}
