package contrib.controller;

import contrib.config.ErrorHandler;
import contrib.domain.Contribution;
import contrib.domain.ContributionCategory;
import contrib.repository.ContributionCategoryRepository;
import contrib.repository.ContributionRepository;
import contrib.security.ScopeResolver;
import contrib.service.ContributionService;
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
import org.springframework.web.bind.annotation.RestController;

// Member checkout facade. Maps HTTP to the service only. Owns no rules.
// Webhooks live in ContributionWebhookConsumer, bank transfer in BankTransferController, never here.
@RestController
public class ContributionController {

  private final ContributionService contributions;
  private final ContributionCategoryRepository categories;
  private final ContributionRepository records;

  public ContributionController(ContributionService contributions,
      ContributionCategoryRepository categories, ContributionRepository records) {
    this.contributions = contributions;
    this.categories = categories;
    this.records = records;
  }

  // Creates one pending contribution. Repeat key returns the first record.
  @PostMapping("/contributions")
  public ResponseEntity<Map<String, Object>> submit(
      @RequestHeader("Idempotency-Key") String key,
      @RequestBody Map<String, Object> body,
      Principal principal,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestHeader(value = "X-Correlation-Id", required = false) String correlationId) {
    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(principal, authorization);
    Long churchId = CallerBinding.scopeOf(caller);
    ContributionService.SubmitCommand command = new ContributionService.SubmitCommand(churchId,
        CallerBinding.asLong(body.get("category_id"), "category"),
        CallerBinding.memberOf(caller),
        CallerBinding.asLong(body.get("amountMinor"), "amountMinor"),
        CallerBinding.asString(body.get("currency")), key,
        body.get("email") == null ? null : body.get("email").toString(), caller.subject(),
        CallerBinding.correlationOf(correlationId));
    ContributionService.SubmitResult result = contributions.submit(command);
    HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
    return ResponseEntity.status(status).body(present(result.contribution()));
  }

  // Lists active categories inside caller church scope. Inactive never appears.
  @GetMapping("/contributions/categories")
  public ResponseEntity<List<Map<String, Object>>> categories(Principal principal,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(principal, authorization);
    Long churchId = CallerBinding.scopeOf(caller);
    List<Map<String, Object>> out = new ArrayList<>();
    for (ContributionCategory category : categories.findByChurchIdAndActive(churchId, true)) {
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

  // Returns one receipt inside caller scope. Out-of-scope reads deny closed.
  @GetMapping("/contributions/{id}")
  public ResponseEntity<Map<String, Object>> receipt(@PathVariable("id") String id,
      Principal principal,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    ScopeResolver.VerifiedCaller caller = CallerBinding.caller(principal, authorization);
    Long churchId = CallerBinding.scopeOf(caller);
    Long recordId = CallerBinding.asId(id);
    return records.findByChurchIdAndId(churchId, recordId).map(found ->
        ResponseEntity.ok(present(found))).orElseThrow(ErrorHandler.ScopeDeniedException::new);
  }

  // Presents one contribution with canonical snake_case codes.
  private Map<String, Object> present(Contribution contribution) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("id", String.valueOf(contribution.getId()));
    row.put("church_id", String.valueOf(contribution.getChurchId()));
    row.put("category_id", String.valueOf(contribution.getCategoryId()));
    row.put("member_id", String.valueOf(contribution.getMemberId()));
    row.put("amountMinor", contribution.getAmountMinor());
    row.put("currency", contribution.getCurrency().name());
    row.put("status", contribution.getStatus().name().toLowerCase());
    row.put("gateway_reference", contribution.getGatewayReference());
    return row;
  }
}
