package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.repository.ContributionRepository;
import contrib.security.ScopeResolver;
import contrib.service.ReportingService;
import contrib.service.TotalsPresenter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// Pure unit checks for the church-scoped reporting reads (FR-013, FR-014).
class ReportingServiceTest {

  private static final long CHURCH = 7L;
  private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

  private ContributionRepository repository;
  private TotalsPresenter presenter;
  private ReportingService service;

  @BeforeEach
  void setUp() {
    repository = mock(ContributionRepository.class);
    presenter = mock(TotalsPresenter.class);
    service = new ReportingService(repository, presenter);
  }

  private static ScopeResolver.VerifiedCaller caller(String... churchIds) {
    return new ScopeResolver.VerifiedCaller("admin-1", Set.of(churchIds), true);
  }

  private static Contribution gift(long categoryId, Contribution.Status status, Instant createdAt) {
    Contribution gift = new Contribution(CHURCH, categoryId, 21L, 5000L,
        Contribution.Currency.NGN, "key-" + categoryId + "-" + status, "ref-" + categoryId);
    if (status == Contribution.Status.SETTLED || status == Contribution.Status.REVERSED) {
      gift.transitionTo(Contribution.Status.SETTLED);
    }
    if (status == Contribution.Status.REVERSED) {
      gift.transitionTo(Contribution.Status.REVERSED);
    }
    if (status == Contribution.Status.FAILED) {
      gift.transitionTo(Contribution.Status.FAILED);
    }
    writeField(gift, "createdAt", createdAt);
    return gift;
  }

  private static void writeField(Object target, String name, Object value) {
    try {
      Field field = target.getClass().getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
    } catch (ReflectiveOperationException ex) {
      throw new AssertionError(ex);
    }
  }

  private static Contribution bare() {
    try {
      Constructor<Contribution> constructor = Contribution.class.getDeclaredConstructor();
      constructor.setAccessible(true);
      return constructor.newInstance();
    } catch (ReflectiveOperationException ex) {
      throw new AssertionError(ex);
    }
  }

  @Test
  void constructorRejectsNullDependencies() {
    assertThrows(NullPointerException.class, () -> new ReportingService(null, presenter));
    assertThrows(NullPointerException.class, () -> new ReportingService(repository, null));
  }

  @Test
  void nullFilters_usesScopedBaseQuery() {
    Contribution gift = gift(9L, Contribution.Status.PENDING, NOW);
    when(repository.findByChurchId(CHURCH)).thenReturn(List.of(gift));

    assertEquals(List.of(gift), service.records(null, caller("7")));
    verify(repository).findByChurchId(CHURCH);
  }

  @Test
  void blankFilters_areIgnored() {
    Map<String, String> filters = new HashMap<>();
    filters.put("category_id", " ");
    filters.put("status", "");
    filters.put("from", "  ");
    filters.put("to", null);
    Contribution gift = gift(9L, Contribution.Status.PENDING, NOW);
    when(repository.findByChurchId(CHURCH)).thenReturn(List.of(gift));

    assertEquals(List.of(gift), service.records(filters, caller("7")));
    verify(repository).findByChurchId(CHURCH);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15})
  void everyFilterCombination_queriesAndFilters(int mask) {
    boolean category = (mask & 1) != 0;
    boolean status = (mask & 2) != 0;
    boolean from = (mask & 4) != 0;
    boolean to = (mask & 8) != 0;
    Contribution matching = gift(9L, Contribution.Status.SETTLED, NOW);
    when(repository.findByChurchIdAndCategoryId(CHURCH, 9L)).thenReturn(List.of(matching));
    when(repository.findByChurchIdAndStatus(CHURCH, Contribution.Status.SETTLED))
        .thenReturn(List.of(matching));
    when(repository.findByChurchId(CHURCH)).thenReturn(List.of(matching));
    Map<String, String> filters = new LinkedHashMap<>();
    if (category) {
      filters.put("category_id", "9");
    }
    if (status) {
      filters.put("status", "settled");
    }
    if (from) {
      filters.put("from", NOW.minusSeconds(60).toString());
    }
    if (to) {
      filters.put("to", NOW.plusSeconds(60).toString());
    }

    assertEquals(List.of(matching), service.records(filters, caller("7")));
    if (category) {
      verify(repository).findByChurchIdAndCategoryId(CHURCH, 9L);
    } else if (status) {
      verify(repository).findByChurchIdAndStatus(CHURCH, Contribution.Status.SETTLED);
    } else {
      verify(repository).findByChurchId(CHURCH);
    }
    verifyNoMoreInteractions(repository);
  }

  @Test
  void categoryQuery_stillAppliesCategoryFilter() {
    Contribution kept = gift(9L, Contribution.Status.PENDING, NOW);
    Contribution other = gift(10L, Contribution.Status.PENDING, NOW);
    when(repository.findByChurchIdAndCategoryId(CHURCH, 9L)).thenReturn(List.of(kept, other));

    assertEquals(List.of(kept), service.records(Map.of("category_id", "9"), caller("7")));
  }

  @Test
  void statusQuery_stillAppliesStatusFilter() {
    Contribution kept = gift(9L, Contribution.Status.SETTLED, NOW);
    Contribution other = gift(9L, Contribution.Status.PENDING, NOW);
    when(repository.findByChurchIdAndStatus(CHURCH, Contribution.Status.SETTLED))
        .thenReturn(List.of(kept, other));

    assertEquals(List.of(kept), service.records(Map.of("status", "settled"), caller("7")));
  }

  @Test
  void categoryAndStatus_useCategoryQueryAndApplyBoth() {
    Contribution kept = gift(9L, Contribution.Status.SETTLED, NOW);
    Contribution wrongStatus = gift(9L, Contribution.Status.PENDING, NOW);
    Contribution wrongCategory = gift(10L, Contribution.Status.SETTLED, NOW);
    when(repository.findByChurchIdAndCategoryId(CHURCH, 9L))
        .thenReturn(List.of(kept, wrongStatus, wrongCategory));

    assertEquals(List.of(kept),
        service.records(Map.of("category_id", "9", "status", "SETTLED"), caller("7")));
    verify(repository).findByChurchIdAndCategoryId(CHURCH, 9L);
    verifyNoMoreInteractions(repository);
  }

  @Test
  void filtersAreTrimmedAndStatusIsCaseInsensitive() {
    Contribution gift = gift(9L, Contribution.Status.SETTLED, NOW);
    when(repository.findByChurchIdAndCategoryId(CHURCH, 9L)).thenReturn(List.of(gift));

    assertEquals(List.of(gift),
        service.records(Map.of("category_id", " 9 ", "status", " SeTtLeD "), caller(" 7 ")));
  }

  @Test
  void dateFilters_excludeOutOfRangeAndDropMissingTimestamp() {
    Contribution gift = gift(9L, Contribution.Status.PENDING, NOW);
    Contribution bare = bare();
    when(repository.findByChurchId(CHURCH)).thenReturn(List.of(gift), List.of(gift),
        List.of(gift), List.of(gift), List.of(bare), List.of(bare), List.of(bare));

    assertTrue(service.records(Map.of("from", NOW.plusSeconds(1).toString()), caller("7"))
        .isEmpty());
    assertEquals(List.of(gift), service.records(Map.of("from", NOW.toString()), caller("7")));
    assertTrue(service.records(Map.of("to", NOW.minusSeconds(1).toString()), caller("7"))
        .isEmpty());
    assertEquals(List.of(gift), service.records(Map.of("to", NOW.toString()), caller("7")));
    assertTrue(service.records(Map.of("from", NOW.toString()), caller("7")).isEmpty());
    assertTrue(service.records(Map.of("to", NOW.toString()), caller("7")).isEmpty());
    assertEquals(List.of(bare), service.records(Map.of(), caller("7")));
  }

  @Test
  void nullRecordsInBase_areSkipped() {
    Contribution gift = gift(9L, Contribution.Status.PENDING, NOW);
    when(repository.findByChurchId(CHURCH)).thenReturn(Arrays.asList(gift, null));

    assertEquals(List.of(gift), service.records(Map.of(), caller("7")));
  }

  @Test
  void emptyOrNullBase_returnsEmpty() {
    when(repository.findByChurchId(CHURCH)).thenReturn(List.of(), null);

    assertTrue(service.records(Map.of(), caller("7")).isEmpty());
    assertTrue(service.records(Map.of(), caller("7")).isEmpty());
  }

  @Test
  void invalidCategory_returnsValidationFailure() {
    ErrorHandler.ValidationFailedException ex = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> service.records(Map.of("category_id", "nine"), caller("7")));

    assertEquals("category_id", ex.fieldName());
  }

  @Test
  void invalidStatus_returnsValidationFailure() {
    ErrorHandler.ValidationFailedException ex = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> service.records(Map.of("status", "lost"), caller("7")));

    assertEquals("status", ex.fieldName());
  }

  @Test
  void invalidDateFilters_returnValidationFailure() {
    ErrorHandler.ValidationFailedException from = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> service.records(Map.of("from", "yesterday"), caller("7")));
    ErrorHandler.ValidationFailedException to = assertThrows(
        ErrorHandler.ValidationFailedException.class,
        () -> service.records(Map.of("to", "tomorrow"), caller("7")));

    assertEquals("from", from.fieldName());
    assertEquals("to", to.fieldName());
  }

  @Test
  void unresolvedScope_isDenied() {
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.records(Map.of(), caller("7", "8")));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.records(Map.of(), caller(" ")));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.records(Map.of(), caller("church-a")));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.records(Map.of(), null));
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.records(Map.of(), new ScopeResolver.VerifiedCaller(
            "admin-1", Set.of("7"), false)));
  }

  @Test
  void totals_delegatesToPresenter() {
    List<Contribution> gifts = List.of(gift(9L, Contribution.Status.SETTLED, NOW));
    when(repository.findByChurchId(CHURCH)).thenReturn(gifts);
    when(presenter.subtotals(gifts)).thenReturn(Map.of("NGN", 5000L));

    assertEquals(Map.of("NGN", 5000L), service.totals(caller("7")));
    verify(repository).findByChurchId(CHURCH);
  }

  @Test
  void totals_deniedScopeThrows() {
    assertThrows(ErrorHandler.ScopeDeniedException.class,
        () -> service.totals(caller("7", "8")));
  }
}
