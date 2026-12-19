package contrib.controller;

import contrib.config.ContributionPagingProperties;
import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.domain.ContributionChannel;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionHistoryQuery;
import contrib.repository.ContributionRepository;
import contrib.security.MemberEligibilityGuard;
import contrib.security.ScopeResolver;
import contrib.service.BankTransferService;
import contrib.service.ContributionService;
import contrib.service.ReceiptService;
import java.security.Principal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Member giving facade. Maps HTTP to services only. Owns no rules.
// Every endpoint runs the eligibility guard before it reads or writes.
@RestController
public class ContributionController {

  // OpenAPI caps history at 50 rows even when the deployment allows more.
  private static final int HISTORY_MAX_SIZE = 50;

  private final ContributionService contributions;
  private final BankTransferService transfers;
  private final ContributionCategoryRepository categories;
  private final ContributionRepository records;
  private final ContributionHistoryQuery history;
  private final ReceiptService receipts;
  private final ContributionPagingProperties paging;

  public ContributionController(ContributionService contributions,
      BankTransferService transfers, ContributionCategoryRepository categories,
      ContributionRepository records, ContributionHistoryQuery history,
      ReceiptService receipts, ContributionPagingProperties paging) {
    this.contributions = contributions;
    this.transfers = transfers;
    this.categories = categories;
    this.records = records;
    this.history = history;
    this.receipts = receipts;
    this.paging = paging;
  }

  // Creates one pending contribution. Repeat key returns the first record.
  @PostMapping("/contributions")
  public ResponseEntity<Map<String, Object>> submit(
      @RequestHeader("Idempotency-Key") String key,
      @RequestBody Map<String, Object> body,
      Principal principal,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
    MemberEligibilityGuard.requireEligible(principal);
    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(principal, authorization);
    Long churchId = CallerBinding.scopeOf(caller);
    String corr = CallerBinding.correlationOf(correlationId);
    ContributionChannel channel = CallerBinding.asChannel(body.get("channel"));
    if (channel == ContributionChannel.DEDICATED_VIRTUAL_ACCOUNT) {
      BankTransferService.BankTransferResult result = transfers.submitBankTransfer(
          new BankTransferService.BankTransferCommand(churchId,
              CallerBinding.asLong(body.get("category_id"), "category"),
              CallerBinding.memberOf(caller),
              CallerBinding.asLong(body.get("amountMinor"), "amountMinor"),
              CallerBinding.asString(body.get("currency")), key, caller.subject(), corr));
      HttpStatus transferStatus = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
      return ResponseEntity.status(transferStatus).body(
          BankTransferController.presentTransfer(result));
    }
    ContributionService.SubmitCommand command = new ContributionService.SubmitCommand(churchId,
        CallerBinding.asLong(body.get("category_id"), "category"),
        CallerBinding.memberOf(caller),
        CallerBinding.asLong(body.get("amountMinor"), "amountMinor"),
        CallerBinding.asString(body.get("currency")), key,
        body.get("email") == null ? null : body.get("email").toString(), caller.subject(),
        corr, channel);
    ContributionService.SubmitResult result = contributions.submit(command);
    HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
    return ResponseEntity.status(status).body(
        ContributionPresenter.present(result.contribution(), result.checkoutUrl()));
  }

  // Lists active categories inside caller church scope. Inactive never appears.
  @GetMapping("/contributions/categories")
  public ResponseEntity<List<Map<String, Object>>> categories(Principal principal,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    MemberEligibilityGuard.requireEligible(principal);
    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(principal, authorization);
    Long churchId = CallerBinding.scopeOf(caller);
    List<Map<String, Object>> out = new ArrayList<>();
    for (ContributionCategory category : categories.findByChurchIdAndActive(churchId, true)) {
      if (!category.isSubmittable()) {
        continue;
      }
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("id", String.valueOf(category.getId()));
      row.put("name", category.getName());
      row.put("type", category.getType().name().toLowerCase().replace('_', '-'));
      row.put("currency", category.getCurrency().name());
      row.put("active", true);
      out.add(row);
    }
    return ResponseEntity.ok(out);
  }

  // One page of caller-owned history with optional filters and per-currency totals.
  @GetMapping("/contributions")
  public ResponseEntity<Map<String, Object>> history(
      @RequestParam(value = "categoryId", required = false) Long categoryId,
      @RequestParam(value = "status", required = false) String status,
      @RequestParam(value = "currency", required = false) String currency,
      @RequestParam(value = "from", required = false) String from,
      @RequestParam(value = "to", required = false) String to,
      @RequestParam(value = "page", defaultValue = "0") int page,
      @RequestParam(value = "size", defaultValue = "20") int size,
      Principal principal,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    MemberEligibilityGuard.requireEligible(principal);
    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(principal, authorization);
    int safePage = Math.max(page, 0);
    int safeSize = Math.min(HISTORY_MAX_SIZE, paging.cappedSize(size));
    ContributionHistoryQuery.HistoryPage found = history.read(
        new ContributionHistoryQuery.Filter(CallerBinding.scopeOf(caller),
            CallerBinding.memberOf(caller), categoryId, HistoryParams.status(status),
            HistoryParams.currency(currency), HistoryParams.from(from), HistoryParams.to(to),
            safePage, safeSize));
    List<Map<String, Object>> items = new ArrayList<>();
    for (Contribution row : found.items()) {
      items.add(ContributionPresenter.present(row));
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("items", items);
    out.put("page", safePage);
    out.put("size", safeSize);
    out.put("totalItems", found.totalItems());
    out.put("totals", found.totals());
    return ResponseEntity.ok(out);
  }

  // Returns one contribution inside caller scope and caller ownership.
  @GetMapping("/contributions/{id}")
  public ResponseEntity<Map<String, Object>> read(@PathVariable("id") String id,
      Principal principal,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    MemberEligibilityGuard.requireEligible(principal);
    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(principal, authorization);
    return ResponseEntity.ok(ContributionPresenter.present(
        owned(CallerBinding.scopeOf(caller), caller, id)));
  }

  // Returns the receipt of one settled contribution. Unsettled reads are 409.
  @GetMapping("/contributions/{id}/receipt")
  public ResponseEntity<Map<String, Object>> receipt(@PathVariable("id") String id,
      Principal principal,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    MemberEligibilityGuard.requireEligible(principal);
    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(principal, authorization);
    ReceiptService.Receipt receipt = receipts.of(
        owned(CallerBinding.scopeOf(caller), caller, id));
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("reference", receipt.reference());
    out.put("amountMinor", receipt.amountMinor());
    out.put("currency", receipt.currency());
    out.put("settledAt", receipt.settledAt());
    out.put("status", receipt.status());
    out.put("shareText", receipt.shareText());
    return ResponseEntity.ok(out);
  }

  // Loads one row in church scope, then enforces member ownership.
  private Contribution owned(Long churchId, ScopeResolver.VerifiedCaller caller, String id) {
    Contribution found = records.findByChurchIdAndId(churchId, CallerBinding.asId(id))
        .orElseThrow(ErrorHandler.ScopeDeniedException::new);
    Long memberId = CallerBinding.memberOf(caller);
    if (!memberId.equals(found.getMemberId())) {
      throw new ErrorHandler.ForbiddenException();
    }
    return found;
  }

}
