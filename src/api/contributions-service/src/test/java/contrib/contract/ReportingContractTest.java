package contrib.contract;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import contrib.config.ErrorHandler;
import contrib.controller.AdminReportingController;
import contrib.domain.Contribution;
import contrib.security.ScopeResolver;
import contrib.service.ReportingService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Contract test for GET /admin/contributions and GET /admin/contributions/totals.
 *
 * <p>Covers the reporting replies from contracts/contributions-api.openapi.yaml.
 * Records stay inside caller church scope with category, status, and date
 * filters. The controller forwards every filter to the service, which applies
 * them in the database query before pagination. Totals return one subtotal per
 * currency over settled records only, with zero conversion. Cross-church
 * requests receive 403 with zero records and zero side effects.
 *
 * <p>Controller-shape only: the service is mocked, so church isolation is
 * proven by ReportingIsolationTest; this file pins the HTTP shape only.
 */
class ReportingContractTest {

  private static final String RECORDS_PATH = "/admin/contributions";
  private static final String TOTALS_PATH = "/admin/contributions/totals";

  private MockMvc mockMvc;

  private ReportingService reportingService;

  @BeforeEach
  void setUp() {
    reportingService = mock(ReportingService.class);
    mockMvc = MockMvcBuilders.standaloneSetup(new AdminReportingController(reportingService))
        .setControllerAdvice(new ErrorHandler())
        .build();
  }

  @Test
  void recordsWithAllFilters_returns200AndForwardsFiltersToQuery() throws Exception {
    when(reportingService.records(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
        .thenReturn(List.of(
            settled(7L, 9L, 21L, 5000L, Contribution.Currency.NGN, "key-001"),
            settled(7L, 9L, 22L, 200L, Contribution.Currency.USD, "key-002")));

    mockMvc.perform(get(RECORDS_PATH)
            .principal(caller())
            .param("category_id", "9")
            .param("status", "settled")
            .param("from", "2026-12-01T00:00:00Z")
            .param("to", "2026-12-09T00:00:00Z"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(2)))
        .andExpect(jsonPath("$[0].amountMinor").value(5000))
        .andExpect(jsonPath("$[0].currency").value("NGN"))
        .andExpect(jsonPath("$[0].status").value("SETTLED"))
        .andExpect(jsonPath("$[1].currency").value("USD"));

    verify(reportingService).records(argThat(filters ->
        "9".equals(filters.get("category_id"))
            && "settled".equals(filters.get("status"))
            && "2026-12-01T00:00:00Z".equals(filters.get("from"))
            && "2026-12-09T00:00:00Z".equals(filters.get("to"))),
        any(ScopeResolver.VerifiedCaller.class));
    verifyNoMoreInteractions(reportingService);
  }

  @Test
  void recordsWithoutFilters_returns200ScopedRecords() throws Exception {
    when(reportingService.records(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
        .thenReturn(List.of(
            settled(7L, 9L, 21L, 5000L, Contribution.Currency.NGN, "key-001")));

    mockMvc.perform(get(RECORDS_PATH).principal(caller()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].churchId").value(7))
        .andExpect(jsonPath("$[0].amountMinor").value(5000));
  }

  @Test
  void totalsSettledOnly_returns200OneSubtotalPerCurrency() throws Exception {
    when(reportingService.totals(any(ScopeResolver.VerifiedCaller.class)))
        .thenReturn(Map.of("NGN", 15000L, "USD", 200L));

    mockMvc.perform(get(TOTALS_PATH).principal(caller()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.NGN").value(15000))
        .andExpect(jsonPath("$.USD").value(200))
        .andExpect(jsonPath("$.*", hasSize(2)));
  }

  @Test
  void totalsEmptyScope_returns200ZeroSubtotals() throws Exception {
    when(reportingService.totals(any(ScopeResolver.VerifiedCaller.class)))
        .thenReturn(Map.of());

    mockMvc.perform(get(TOTALS_PATH).principal(caller()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.*", hasSize(0)));
  }

  @Test
  void crossChurchRecords_returns403WithZeroRecordsAndZeroSideEffects() throws Exception {
    when(reportingService.records(anyMap(), any(ScopeResolver.VerifiedCaller.class)))
        .thenThrow(new ErrorHandler.ScopeDeniedException());

    mockMvc.perform(get(RECORDS_PATH).principal(caller()).param("category_id", "9"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"))
        .andExpect(jsonPath("$.id").doesNotExist());

    verify(reportingService, times(1))
        .records(anyMap(), any(ScopeResolver.VerifiedCaller.class));
    verifyNoMoreInteractions(reportingService);
  }

  @Test
  void crossChurchTotals_returns403WithZeroSideEffects() throws Exception {
    when(reportingService.totals(any(ScopeResolver.VerifiedCaller.class)))
        .thenThrow(new ErrorHandler.ScopeDeniedException());

    mockMvc.perform(get(TOTALS_PATH).principal(caller()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"))
        .andExpect(jsonPath("$.NGN").doesNotExist())
        .andExpect(jsonPath("$.USD").doesNotExist());

    verify(reportingService, times(1)).totals(any(ScopeResolver.VerifiedCaller.class));
    verifyNoMoreInteractions(reportingService);
  }

  @Test
  void recordsWithoutIdentity_returns401() throws Exception {
    mockMvc.perform(get(RECORDS_PATH))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));
  }

  private TestingAuthenticationToken caller() {
    TestingAuthenticationToken token = new TestingAuthenticationToken(
        "admin-1", null, "ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN");
    token.setAuthenticated(true);
    return token;
  }

  private static Contribution settled(long churchId, long categoryId, long memberId,
      long amountMinor, Contribution.Currency currency, String key) {
    Contribution gift = new Contribution(churchId, categoryId, memberId, amountMinor,
        currency, key, "ref-" + key);
    gift.transitionTo(Contribution.Status.SETTLED);
    return gift;
  }
}
