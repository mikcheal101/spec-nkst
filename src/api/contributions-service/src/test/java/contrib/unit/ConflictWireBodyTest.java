package contrib.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.messaging.OutboxRelay;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.service.BankTransferService;
import contrib.service.IdempotencyService;
import contrib.service.ReceiptService;
import contrib.service.VirtualAccountService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

// Wire bodies for 409 conflicts: the precise service code must survive the
// generic exception branch, and a conflict must never read as retryable.
class ConflictWireBodyTest {

  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    ContributionRepository contributions = mock(ContributionRepository.class);
    ContributionCategoryRepository categories = mock(ContributionCategoryRepository.class);
    ContributionAuditEventRepository audits = mock(ContributionAuditEventRepository.class);
    IdempotencyService idempotency = mock(IdempotencyService.class);
    OutboxRelay outbox = mock(OutboxRelay.class);
    VirtualAccountService accounts = mock(VirtualAccountService.class);

    Contribution settled = new Contribution(7L, 3L, 9L, 5_000L,
        Contribution.Currency.NGN, "key-001", "ref-001");
    settled.transitionTo(Contribution.Status.SETTLED);
    when(idempotency.findExisting(7L, 9L, "key-001")).thenReturn(Optional.of(settled));
    when(idempotency.replayOrThrow(eq(7L), eq("key-001"), any(), any()))
        .thenReturn(Optional.of(settled));

    BankTransferService transfers = new BankTransferService(contributions, categories,
        audits, idempotency, outbox, accounts);
    mvc = MockMvcBuilders.standaloneSetup(new ConflictProbe(transfers, new ReceiptService()))
        .setControllerAdvice(new ErrorHandler())
        .build();
  }

  @Test
  void contributionFinalCarriesPreciseCodeAndTerminalMessage() throws Exception {
    String body = perform("/probe/contribution-final", "corr-final");

    assertEquals("{\"code\":\"CONTRIBUTION_FINAL\","
        + "\"message\":\"Contribution is already final; retrying will not change the outcome.\","
        + "\"correlationId\":\"corr-final\"}", body);
  }

  @Test
  void contributionNotSettledCarriesPreciseCodeAndMessage() throws Exception {
    String body = perform("/probe/not-settled", "corr-receipt");

    assertEquals("{\"code\":\"CONTRIBUTION_NOT_SETTLED\","
        + "\"message\":\"Contribution is not settled; no receipt is available.\","
        + "\"correlationId\":\"corr-receipt\"}", body);
  }

  @Test
  void unmappedConflictIsNotLabelledRetryable() throws Exception {
    String body = perform("/probe/unmapped-conflict", "corr-unmapped");

    assertEquals("{\"code\":\"CONFLICT\","
        + "\"message\":\"Request conflicts with the current state; retrying unchanged will not help.\","
        + "\"correlationId\":\"corr-unmapped\"}", body);
  }

  @Test
  void conflictWithoutReasonFallsBackToStatusCode() throws Exception {
    String body = perform("/probe/conflict-no-reason", "corr-no-reason");

    assertEquals("{\"code\":\"CONFLICT\","
        + "\"message\":\"Request conflicts with the current state; retrying unchanged will not help.\","
        + "\"correlationId\":\"corr-no-reason\"}", body);
  }

  @Test
  void conflictReasonIsIgnoredForAnotherStatus() throws Exception {
    String body = perform("/probe/bad-request-reason", "corr-bad");

    assertEquals("{\"code\":\"BAD_REQUEST\","
        + "\"message\":\"Transient fault. Retry the request.\","
        + "\"correlationId\":\"corr-bad\"}", body);
  }

  private String perform(String path, String correlation) throws Exception {
    MvcResult result = mvc.perform(get(path).header("X-Correlation-Id", correlation))
        .andExpect(status().is4xxClientError())
        .andReturn();
    return result.getResponse().getContentAsString();
  }

  @RestController
  static class ConflictProbe {

    private final BankTransferService transfers;
    private final ReceiptService receipts;

    ConflictProbe(BankTransferService transfers, ReceiptService receipts) {
      this.transfers = transfers;
      this.receipts = receipts;
    }

    @GetMapping("/probe/contribution-final")
    void contributionFinal() {
      transfers.submitBankTransfer(new BankTransferService.BankTransferCommand(
          7L, 3L, 9L, 5_000L, "NGN", "key-001", "member-1", "corr-internal"));
    }

    @GetMapping("/probe/not-settled")
    void notSettled() {
      receipts.of(new Contribution(7L, 3L, 9L, 5_000L,
          Contribution.Currency.NGN, "key-001", "ref-001"));
    }

    @GetMapping("/probe/unmapped-conflict")
    void unmappedConflict() {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "SOMETHING_ELSE");
    }

    @GetMapping("/probe/conflict-no-reason")
    void conflictNoReason() {
      throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @GetMapping("/probe/bad-request-reason")
    void badRequestReason() {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CONTRIBUTION_FINAL");
    }
  }
}
