package contrib.controller;

import contrib.security.MemberEligibilityGuard;
import contrib.security.ScopeResolver;
import contrib.service.BankTransferService;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

// Bank-transfer initiation facade. Maps HTTP to the service only. Owns no rules.
@RestController
public class BankTransferController {

  private final BankTransferService transfers;

  public BankTransferController(BankTransferService transfers) {
    this.transfers = transfers;
  }

  // Issues one dedicated virtual account for a pending contribution. No checkout.
  @PostMapping("/contributions/bank-transfer/initiate")
  public ResponseEntity<Map<String, Object>> initiate(
      @RequestHeader("Idempotency-Key") String key,
      @RequestBody Map<String, Object> body,
      Principal principal,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
    MemberEligibilityGuard.requireEligible(principal);
    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(principal, authorization);
    Long churchId = CallerBinding.scopeOf(caller);
    BankTransferService.BankTransferCommand command =
        new BankTransferService.BankTransferCommand(churchId,
            CallerBinding.asLong(body.get("category_id"), "category"),
            CallerBinding.memberOf(caller),
            CallerBinding.asLong(body.get("amountMinor"), "amountMinor"),
            CallerBinding.asString(body.get("currency")), key, caller.subject(),
            CallerBinding.correlationOf(correlationId));
    BankTransferService.BankTransferResult result = transfers.submitBankTransfer(command);
    HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
    return ResponseEntity.status(status).body(presentTransfer(result));
  }

  // Presents one bank-transfer initiation in the canonical Contribution shape
  // plus the issued account, so both submit channels answer with one schema.
  static Map<String, Object> presentTransfer(BankTransferService.BankTransferResult result) {
    Map<String, Object> row = new LinkedHashMap<>(ContributionPresenter.present(result.contribution()));
    Map<String, Object> account = new LinkedHashMap<>();
    account.put("accountNumber", result.account().accountNumber());
    account.put("bankName", result.account().bankName());
    account.put("accountName", result.account().accountName());
    account.put("amountMinor", result.account().amountMinor());
    account.put("currency", result.account().currency());
    account.put("reference", result.account().reference());
    row.put("account", account);
    return row;
  }
}
