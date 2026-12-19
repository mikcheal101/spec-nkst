package contrib.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import contrib.domain.Contribution;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** T057 predicate builder: church and member first, then only supplied filters. */
class ContributionHistoryQueryTest {

  private static final Instant FROM = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant TO = Instant.parse("2026-12-16T00:00:00Z");

  private static ContributionHistoryQuery.Filter filter(Long categoryId,
      Contribution.Status status, Contribution.Currency currency, Instant from, Instant to) {
    return new ContributionHistoryQuery.Filter(1L, 2L, categoryId, status, currency,
        from, to, 0, 20);
  }

  @Test
  void noFiltersKeepsChurchAndMemberOnly() {
    ContributionHistoryQuery.Where where = ContributionHistoryQuery.where(filter(
        null, null, null, null, null));

    assertEquals(" WHERE c.churchId = :churchId AND c.memberId = :memberId",
        where.jpql());
    assertEquals(2, where.params().size());
    assertEquals(1L, where.params().get("churchId"));
    assertEquals(2L, where.params().get("memberId"));
  }

  @Test
  void everyFilterAppendsItsPredicateAndParameter() {
    ContributionHistoryQuery.Where where = ContributionHistoryQuery.where(filter(3L,
        Contribution.Status.SETTLED, Contribution.Currency.GBP, FROM, TO));

    assertTrue(where.jpql().contains("c.categoryId = :categoryId"));
    assertTrue(where.jpql().contains("c.status = :status"));
    assertTrue(where.jpql().contains("c.currency = :currency"));
    assertTrue(where.jpql().contains("c.createdAt >= :fromInstant"));
    assertTrue(where.jpql().contains("c.createdAt < :toInstant"));
    assertEquals(3L, where.params().get("categoryId"));
    assertEquals(Contribution.Status.SETTLED, where.params().get("status"));
    assertEquals(Contribution.Currency.GBP, where.params().get("currency"));
    assertEquals(FROM, where.params().get("fromInstant"));
    assertEquals(TO, where.params().get("toInstant"));
    assertEquals(7, where.params().size());
  }

  @Test
  void invalidPageSizeAndOwnerAreRejected() {
    assertThrows(IllegalArgumentException.class,
        () -> new ContributionHistoryQuery.Filter(1L, 2L, null, null, null, null, null, -1, 20));
    assertThrows(IllegalArgumentException.class,
        () -> new ContributionHistoryQuery.Filter(1L, 2L, null, null, null, null, null, 0, 0));
    assertThrows(NullPointerException.class,
        () -> new ContributionHistoryQuery.Filter(null, 2L, null, null, null, null, null, 0, 20));
    assertThrows(NullPointerException.class,
        () -> new ContributionHistoryQuery.Filter(1L, null, null, null, null, null, null, 0, 20));
  }
}
