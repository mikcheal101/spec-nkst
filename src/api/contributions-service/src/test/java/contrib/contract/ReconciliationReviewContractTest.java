package contrib.contract;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import contrib.config.ErrorHandler;
import contrib.controller.AdminReconciliationController;
import contrib.domain.PaymentReconciliation;
import contrib.domain.PaymentReconciliation.MatchResult;
import contrib.repository.PaymentReconciliationRepository;
import contrib.security.ScopeResolver;
import contrib.service.ReconciliationReviewService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Contract test for GET /admin/reconciliations.
 *
 * <p>Returns a bare array of review rows with exactly id, contributionId,
 * gatewayReference, gatewayEventId, matchResult, createdAt, and updatedAt.
 * The church scope comes from the verified principal only. Optional
 * match_result and from/to filters narrow the queue. A conflicting scope
 * gets 403 SCOPE_DENIED with zero records. A bad filter gets 400.
 */
class ReconciliationReviewContractTest {

  private static final String PATH = "/admin/reconciliations";
  private static final Instant RECEIVED = Instant.parse("2026-12-10T10:00:00Z");

  private MockMvc mockMvc;
  private PaymentReconciliationRepository repository;
  private ReconciliationReviewService service;

  @BeforeEach
  void setUp() {
    repository = mock(PaymentReconciliationRepository.class);
    service = new ReconciliationReviewService(repository);
    mockMvc = MockMvcBuilders.standaloneSetup(new AdminReconciliationController(service))
        .setControllerAdvice(new ErrorHandler())
        .build();
  }

  @Test
  void queueWithoutFiltersReturnsExactReviewFields() throws Exception {
    PaymentReconciliation newest =
        row(2L, 11L, MatchResult.UNMATCHED, RECEIVED.plusSeconds(60), null);
    PaymentReconciliation older =
        row(1L, null, MatchResult.MISMATCHED, RECEIVED, RECEIVED.plusSeconds(5));
    when(repository.findForReview(7L, null, null, null)).thenReturn(List.of(newest, older));

    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(2)))
        .andExpect(jsonPath("$[0].id").value(2))
        .andExpect(jsonPath("$[0].contributionId").value(11))
        .andExpect(jsonPath("$[0].gatewayReference").value("ref-2"))
        .andExpect(jsonPath("$[0].gatewayEventId").value("evt-2"))
        .andExpect(jsonPath("$[0].matchResult").value("UNMATCHED"))
        .andExpect(jsonPath("$[0].createdAt").value("2026-12-10T10:01:00Z"))
        .andExpect(jsonPath("$[0].updatedAt").value(nullValue()))
        .andExpect(jsonPath("$[1].id").value(1))
        .andExpect(jsonPath("$[1].contributionId").value(nullValue()))
        .andExpect(jsonPath("$[1].createdAt").value("2026-12-10T10:00:00Z"))
        .andExpect(jsonPath("$[1].updatedAt").value("2026-12-10T10:00:05Z"))
        .andExpect(jsonPath("$[0].churchId").doesNotExist())
        .andExpect(jsonPath("$[0].receivedAt").doesNotExist())
        .andExpect(jsonPath("$[0].processedAt").doesNotExist());

    verify(repository).findForReview(7L, null, null, null);
  }

  @Test
  void queueForwardsEveryFilterAsParsedValues() throws Exception {
    PaymentReconciliation row =
        row(3L, 12L, MatchResult.MISMATCHED, RECEIVED, RECEIVED);
    when(repository.findForReview(7L, MatchResult.MISMATCHED,
        Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-09T00:00:00Z")))
        .thenReturn(List.of(row));

    mockMvc.perform(get(PATH)
            .principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"))
            .param("match_result", "MISMATCHED")
            .param("from", "2026-12-01T00:00:00Z")
            .param("to", "2026-12-09T00:00:00Z"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].matchResult").value("MISMATCHED"));

    verify(repository).findForReview(7L, MatchResult.MISMATCHED,
        Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-09T00:00:00Z"));
  }

  @Test
  void matchResultFilterIsCaseInsensitiveAndAllowsMatched() throws Exception {
    PaymentReconciliation row =
        row(4L, 13L, MatchResult.MATCHED, RECEIVED, RECEIVED);
    when(repository.findForReview(7L, MatchResult.MATCHED, null, null))
        .thenReturn(List.of(row));

    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"))
            .param("match_result", "matched"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].matchResult").value("MATCHED"));

    verify(repository).findForReview(7L, MatchResult.MATCHED, null, null);
  }

  @Test
  void blankFiltersAreIgnored() throws Exception {
    when(repository.findForReview(7L, null, null, null)).thenReturn(List.of());

    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"))
            .param("match_result", "   ")
            .param("from", "")
            .param("to", "  "))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(0)));

    verify(repository).findForReview(7L, null, null, null);
  }

  @Test
  void nullFiltersMapToListAll() {
    when(repository.findForReview(7L, null, null, null)).thenReturn(List.of());

    service.queue(null, new ScopeResolver.VerifiedCaller("admin-1", Set.of("7"), true));

    verify(repository).findForReview(7L, null, null, null);
  }

  @Test
  void blankFilterValuesMeanUnfiltered() {
    when(repository.findForReview(7L, null, null, null)).thenReturn(List.of());

    service.queue(Map.of("match_result", " ", "from", "", "to", "  "),
        new ScopeResolver.VerifiedCaller("admin-1", Set.of("7"), true));

    verify(repository).findForReview(7L, null, null, null);
  }

  @Test
  void invalidMatchResultReturns400WithCode() throws Exception {
    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"))
            .param("match_result", "REFUNDED"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.id").doesNotExist());

    verifyNoInteractions(repository);
  }

  @Test
  void invalidFromReturns400WithCode() throws Exception {
    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"))
            .param("from", "not-an-instant"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    verifyNoInteractions(repository);
  }

  @Test
  void invalidToReturns400WithCode() throws Exception {
    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN"))
            .param("to", "2026-13-40T00:00:00Z"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

    verifyNoInteractions(repository);
  }

  @Test
  void missingIdentityReturns401() throws Exception {
    mockMvc.perform(get(PATH))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));

    verifyNoInteractions(repository);
  }

  @Test
  void unauthenticatedCallerReturns401() throws Exception {
    TestingAuthenticationToken token = caller("ROLE_CHURCH_7", "ROLE_CHURCH_ADMIN");
    token.setAuthenticated(false);

    mockMvc.perform(get(PATH).principal(token))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));

    verifyNoInteractions(repository);
  }

  @Test
  void unnamedCallerReturns401() throws Exception {
    Authentication unnamed = mock(Authentication.class);
    when(unnamed.isAuthenticated()).thenReturn(true);
    when(unnamed.getName()).thenReturn(null);

    mockMvc.perform(get(PATH).principal(unnamed))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));

    verifyNoInteractions(repository);
  }

  @Test
  void blankNameCallerReturns401() throws Exception {
    Authentication blank = mock(Authentication.class);
    when(blank.isAuthenticated()).thenReturn(true);
    when(blank.getName()).thenReturn("   ");

    mockMvc.perform(get(PATH).principal(blank))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("NO_IDENTITY"));

    verifyNoInteractions(repository);
  }

  @Test
  void conflictingChurchScopeReturns403WithZeroRecords() throws Exception {
    mockMvc.perform(get(PATH)
            .principal(caller("ROLE_CHURCH_7", "ROLE_CHURCH_8")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"))
        .andExpect(jsonPath("$.id").doesNotExist());

    verifyNoInteractions(repository);
  }

  @Test
  void missingChurchScopeReturns403() throws Exception {
    mockMvc.perform(get(PATH).principal(caller("ROLE_CHURCH_ADMIN")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"));

    verifyNoInteractions(repository);
  }

  @Test
  void nonNumericChurchScopeReturns403() throws Exception {
    TestingAuthenticationToken token = caller("ROLE_CHURCH_ADMIN");
    token.setDetails(Map.of("churchId", "west"));

    mockMvc.perform(get(PATH).principal(token))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("SCOPE_DENIED"));

    verifyNoInteractions(repository);
  }

  private static TestingAuthenticationToken caller(String... authorities) {
    TestingAuthenticationToken token =
        new TestingAuthenticationToken("admin-1", null, authorities);
    token.setAuthenticated(true);
    return token;
  }

  private static PaymentReconciliation row(long id, Long contributionId, MatchResult result,
      Instant received, Instant processed) {
    PaymentReconciliation row = mock(PaymentReconciliation.class);
    when(row.getId()).thenReturn(id);
    when(row.getContributionId()).thenReturn(contributionId);
    when(row.getGatewayReference()).thenReturn("ref-" + id);
    when(row.getGatewayEventId()).thenReturn("evt-" + id);
    when(row.getMatchResult()).thenReturn(result);
    when(row.getReceivedAt()).thenReturn(received);
    when(row.getProcessedAt()).thenReturn(processed);
    return row;
  }
}
