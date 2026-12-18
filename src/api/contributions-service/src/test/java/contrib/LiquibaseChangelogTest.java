package contrib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import liquibase.Scope;
import liquibase.change.Change;
import liquibase.change.core.RawSQLChange;
import liquibase.changelog.ChangeLogParameters;
import liquibase.changelog.ChangeSet;
import liquibase.changelog.DatabaseChangeLog;
import liquibase.parser.ChangeLogParser;
import liquibase.parser.ChangeLogParserFactory;
import liquibase.precondition.Precondition;
import liquibase.precondition.core.ColumnExistsPrecondition;
import liquibase.precondition.core.IndexExistsPrecondition;
import liquibase.precondition.core.NotPrecondition;
import liquibase.precondition.core.PreconditionContainer;
import liquibase.precondition.core.TableExistsPrecondition;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;

// Liquibase wiring replaces the removed custom migration config: the master
// changelog baselines the legacy schema and marks an already-migrated
// database ran instead of replaying DDL.
class LiquibaseChangelogTest {

  static final String MASTER = "db/changelog/db.changelog-master.yaml";

  @Test
  void masterListsLegacyBaselineInOrder() throws Exception {
    List<String> ids = changelog().getChangeSets().stream().map(ChangeSet::getId).toList();
    assertEquals(List.of("001-baseline-legacy-contributions",
        "002-contribution-scope", "003-member-idempotency-and-gbp"), ids);
  }

  // The baseline keys on the core contribution table: an existing schema is
  // marked ran, a fresh database runs the legacy SQL.
  @Test
  void baselineMarksRanWhenCoreContributionTableExists() throws Exception {
    TableExistsPrecondition table = assertInstanceOf(TableExistsPrecondition.class,
        nested(changelog().getChangeSets().get(0)));
    assertEquals("contribution", table.getTableName());
  }

  // Later legacy versions are likewise marked ran once their own artifact is
  // present, so a partially migrated database still runs only what is missing.
  @Test
  void laterBaselinesMarkRanOnTheirOwnArtifact() throws Exception {
    List<ChangeSet> changesets = changelog().getChangeSets();
    IndexExistsPrecondition scope = assertInstanceOf(IndexExistsPrecondition.class,
        nested(changesets.get(1)));
    assertEquals("payment_reconciliation", scope.getTableName());
    assertEquals("idx_recon_church_event", scope.getIndexName());
    ColumnExistsPrecondition channel = assertInstanceOf(ColumnExistsPrecondition.class,
        nested(changesets.get(2)));
    assertEquals("contribution", channel.getTableName());
    assertEquals("channel", channel.getColumnName());
  }

  // Every legacy statement stays unsplit: Liquibase's naive splitter would
  // cut IF/END IF procedure bodies, so each change executes one statement.
  @Test
  void legacySqlIsPreservedUnsplit() throws Exception {
    StringBuilder baseline = new StringBuilder();
    for (ChangeSet changeset : changelog().getChangeSets()) {
      assertFalse(changeset.getChanges().isEmpty(), changeset.getId());
      for (Change change : changeset.getChanges()) {
        RawSQLChange sql = assertInstanceOf(RawSQLChange.class, change);
        assertFalse(sql.isSplitStatements(), changeset.getId());
        assertFalse(sql.getSql().isBlank(), changeset.getId());
        if (changeset.getId().equals("001-baseline-legacy-contributions")) {
          baseline.append(sql.getSql()).append('\n');
        }
      }
    }
    assertTrue(baseline.toString().contains("CREATE TABLE IF NOT EXISTS contribution"));
    assertTrue(baseline.toString().contains("CREATE PROCEDURE sp_v1_contribution_keys()"));
  }

  private Precondition nested(ChangeSet changeset) {
    PreconditionContainer container = changeset.getPreconditions();
    assertEquals(PreconditionContainer.FailOption.MARK_RAN, container.getOnFail());
    List<Precondition> nested = container.getNestedPreconditions();
    assertEquals(1, nested.size());
    return assertInstanceOf(NotPrecondition.class, nested.get(0)).getNestedPreconditions()
        .get(0);
  }

  private DatabaseChangeLog changelog() throws Exception {
    ClassLoaderResourceAccessor accessor = new ClassLoaderResourceAccessor();
    return Scope.child(Map.of(Scope.Attr.resourceAccessor.name(), accessor), () -> {
      ChangeLogParser parser = ChangeLogParserFactory.getInstance().getParser(MASTER, accessor);
      return parser.parse(MASTER, new ChangeLogParameters(), accessor);
    });
  }
}
