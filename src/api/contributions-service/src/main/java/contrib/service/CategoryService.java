package contrib.service;

import contrib.config.CurrencyUnsupportedException;
import contrib.config.ErrorHandler;
import contrib.domain.ContributionAuditEvent;
import contrib.domain.ContributionCategory;
import contrib.domain.CurrencyCodes;
import contrib.repository.ContributionAuditEventRepository;
import contrib.repository.ContributionCategoryRepository;
import contrib.security.ScopeResolver;
import contrib.security.SuperAdminGrantStore;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

// Admin category governance (FR-003/FR-004): church-admins in their own church, super-admins anywhere, else 403; deactivation stops submits, past rows stay.
@Service
public class CategoryService {
  private static final Logger LOG = LoggerFactory.getLogger(CategoryService.class);
  private final ContributionCategoryRepository categories;
  private final ContributionAuditEventRepository audits;
  private final SuperAdminGrantStore grants;
  public CategoryService(ContributionCategoryRepository categories,
      ContributionAuditEventRepository audits, SuperAdminGrantStore grants) {
    this.categories = Objects.requireNonNull(categories, "categories");
    this.audits = Objects.requireNonNull(audits, "audits");
    this.grants = Objects.requireNonNull(grants, "grants");
  }
  public record CategoryInput(String name, String type, String currency,
      Boolean active, Long minAmountMinor, Long maxAmountMinor) {}
  @Transactional
  public ContributionCategory create(ScopeResolver.VerifiedCaller caller,
      Set<String> roles, Long churchId, CategoryInput input, String reasonCode) {
    String actor = requireCategoryAdmin(caller, roles, churchId);
    Objects.requireNonNull(input, "input");
    checkBounds(input.minAmountMinor(), input.maxAmountMinor());
    ContributionCategory saved = persist(new ContributionCategory(churchId,
        checkedName(input.name()), parseType(input.type()), parseCurrency(input.currency()),
        input.active(), input.minAmountMinor(), input.maxAmountMinor()));
    audit(churchId, actor, "CATEGORY_CREATED", saved.getId(), reasonCode);
    return saved;
  }
  @Transactional
  public ContributionCategory update(ScopeResolver.VerifiedCaller caller,
      Set<String> roles, Long churchId, Long categoryId,
      CategoryInput input, String reasonCode) {
    String actor = requireCategoryAdmin(caller, roles, churchId);
    Objects.requireNonNull(input, "input");
    ContributionCategory existing = loadScoped(churchId, categoryId);
    checkBounds(input.minAmountMinor(), input.maxAmountMinor());
    boolean active = input.active() == null ? existing.isActive() : input.active();
    String action = active == existing.isActive() ? "CATEGORY_UPDATED" : active ? "CATEGORY_ACTIVATED" : "CATEGORY_DEACTIVATED";
    existing.updateDetails(checkedName(input.name()), parseType(input.type()),
        parseCurrency(input.currency()), active, input.minAmountMinor(), input.maxAmountMinor());
    ContributionCategory saved = persist(existing);
    audit(churchId, actor, action, saved.getId(), reasonCode);
    return saved;
  }
  @Transactional
  public ContributionCategory activate(ScopeResolver.VerifiedCaller caller,
      Set<String> roles, Long churchId, Long categoryId, String reasonCode) {
    return setActive(caller, roles, churchId, categoryId, true, reasonCode);
  }
  @Transactional
  public ContributionCategory deactivate(ScopeResolver.VerifiedCaller caller,
      Set<String> roles, Long churchId, Long categoryId, String reasonCode) {
    return setActive(caller, roles, churchId, categoryId, false, reasonCode);
  }
  public List<ContributionCategory> list(ScopeResolver.VerifiedCaller caller,
      Set<String> roles, Long churchId, Boolean active) {
    requireCategoryAdmin(caller, roles, churchId);
    return active == null ? List.copyOf(categories.findByChurchId(churchId))
        : List.copyOf(categories.findByChurchIdAndActive(churchId, active));
  }
  // Flips the flag on the same row; deactivation stops submits, past rows stay.
  private ContributionCategory setActive(ScopeResolver.VerifiedCaller caller,
      Set<String> roles, Long churchId, Long categoryId, boolean active,
      String reasonCode) {
    String actor = requireCategoryAdmin(caller, roles, churchId);
    ContributionCategory existing = loadScoped(churchId, categoryId);
    existing.updateDetails(existing.getName(), existing.getType(), existing.getCurrency(), active,
        existing.getMinAmountMinor(), existing.getMaxAmountMinor());
    ContributionCategory saved = persist(existing);
    audit(churchId, actor, active ? "CATEGORY_ACTIVATED" : "CATEGORY_DEACTIVATED",
        saved.getId(), reasonCode);
    return saved;
  }
  // Allows church-admins in their own church and super-admins anywhere; all else fails closed.
  private String requireCategoryAdmin(ScopeResolver.VerifiedCaller caller,
      Set<String> roles, Long churchId) {
    if (caller == null || caller.subject() == null || caller.subject().isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    if (churchId == null) {
      throw new ErrorHandler.ValidationFailedException("churchId");
    }
    String actor = caller.subject().trim();
    Set<String> safe = roles == null ? Set.of() : roles;
    if (safe.contains("super-admin") || grants.isSuperAdmin(actor)) {
      return actor;
    }
    if (!safe.contains("church-admin")) {
      throw new ErrorHandler.ForbiddenException();
    }
    try {
      ScopeResolver.requireScopeMatch(caller, String.valueOf(churchId));
    } catch (ScopeResolver.ScopeDeniedException ex) {
      throw new ErrorHandler.ForbiddenException();
    }
    return actor;
  }
  private ContributionCategory loadScoped(Long churchId, Long categoryId) {
    if (categoryId == null) {
      throw new ErrorHandler.ValidationFailedException("categoryId");
    }
    var scoped = categories.findByChurchIdAndId(churchId, categoryId);
    if (scoped.isPresent()) {
      return scoped.get();
    }
    if (categories.existsById(categoryId)) {
      throw new ErrorHandler.ForbiddenException();
    }
    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND");
  }
  private String checkedName(String raw) {
    if (raw == null || raw.isBlank() || raw.trim().length() > 100) {
      throw new ErrorHandler.ValidationFailedException("name");
    }
    return raw.trim();
  }
  private ContributionCategory.CategoryType parseType(String raw) {
    return parseEnum(raw, ContributionCategory.CategoryType.class, "type");
  }
  private ContributionCategory.Currency parseCurrency(String raw) {
    ContributionCategory.Currency parsed = parseEnum(raw, ContributionCategory.Currency.class, "currency");
    if (!CurrencyCodes.isAccepted(parsed.name())) {
      throw new CurrencyUnsupportedException(parsed.name());
    }
    return parsed;
  }
  // Parses tithe/offering/custom-other and currency codes case-insensitively.
  private <E extends Enum<E>> E parseEnum(String raw, Class<E> type, String field) {
    if (raw == null || raw.isBlank()) {
      throw new ErrorHandler.ValidationFailedException(field);
    }
    try {
      return Enum.valueOf(type, CurrencyCodes.normalize(raw).replace('-', '_'));
    } catch (IllegalArgumentException ex) {
      throw new ErrorHandler.ValidationFailedException(field);
    }
  }
  private void checkBounds(Long min, Long max) {
    if ((min != null && min < 0) || (max != null && max < 0)) {
      throw new ErrorHandler.ValidationFailedException("minAmountMinor");
    }
    if (min != null && max != null && min > max) {
      throw new ErrorHandler.ValidationFailedException("maxAmountMinor");
    }
  }
  // Persists one row; a lost optimistic-lock race retries via caller redelivery.
  private ContributionCategory persist(ContributionCategory category) {
    try {
      return categories.save(category);
    } catch (ObjectOptimisticLockingFailureException ex) {
      LOG.warn("code=OPTIMISTIC_LOCK_RETRY church={}", category.getChurchId());
      throw new ErrorHandler.RetryableFaultException();
    }
  }
  // Appends one audit fact, then emits the outbox step only after commit.
  private ContributionAuditEvent audit(Long churchId, String actor,
      String action, Long entityId, String reasonCode) {
    String reason = reasonCode == null || reasonCode.isBlank() ? "ADMIN_REQUEST" : reasonCode.trim();
    ContributionAuditEvent saved = audits.save(new ContributionAuditEvent(churchId, actor, action,
        ContributionAuditEvent.EntityType.CATEGORY, entityId, reason, Instant.now()));
    afterCommit(() -> LOG.info("code=CATEGORY_AUDIT_OUTBOX action={} entity={}", action, entityId));
    return saved;
  }
  private void afterCommit(Runnable task) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      task.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        task.run();
      }
    });
  }
}
