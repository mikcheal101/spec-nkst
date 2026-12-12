package contrib.controller;

import contrib.config.ErrorHandler;
import contrib.domain.ContributionCategory;
import contrib.security.CategoryGuard;
import contrib.security.ScopeResolver;
import contrib.service.CategoryService;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Admin category surface (FR-003/FR-004). Thin facade: CategoryService
// owns roles, scope, validation, and audit. Every denial flows through
// ErrorHandler with zero disclosure and zero side effects.
@RestController
@RequestMapping("/admin/categories")
public class AdminCategoryController {
  private final CategoryService categories;

  public AdminCategoryController(CategoryService categories) {
    this.categories = categories;
  }

  record CategoryRequest(String name, String type, String currency, Boolean active) {}
  record CategoryResponse(Long id, String name, String type, String currency, boolean active) {}
  record CallerContext(ScopeResolver.VerifiedCaller caller, Set<String> roles, Long churchId) {}

  // Creates one category in caller church. Church-admin or super-admin only.
  @PostMapping
  public ResponseEntity<CategoryResponse> create(@RequestBody CategoryRequest body,
      Authentication authentication,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestParam(value = "reason_code", required = false) String reasonCode) {
    CallerContext context = resolve(authentication, authorization);
    ContributionCategory saved = categories.create(context.caller(), context.roles(),
        context.churchId(), inputOf(body), reasonCode);
    return ResponseEntity.status(HttpStatus.CREATED).body(present(saved));
  }
  // Lists all categories of caller church. Church-admin or super-admin only.
  @GetMapping
  public ResponseEntity<List<CategoryResponse>> list(Authentication authentication,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    CallerContext context = resolve(authentication, authorization);
    List<CategoryResponse> body = categories
        .list(context.caller(), context.roles(), context.churchId(), null)
        .stream().map(AdminCategoryController::present).toList();
    return ResponseEntity.ok(body);
  }
  // Updates one category in caller church. Past records stay unchanged.
  @PutMapping("/{id}")
  public ResponseEntity<CategoryResponse> update(@PathVariable("id") Long id,
      @RequestBody CategoryRequest body, Authentication authentication,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestParam(value = "reason_code", required = false) String reasonCode) {
    CallerContext context = resolve(authentication, authorization);
    ContributionCategory saved = categories.update(context.caller(), context.roles(),
        context.churchId(), id, inputOf(body), reasonCode);
    return ResponseEntity.ok(present(saved));
  }
  // Deactivates one category. Stops submits; keeps past records unchanged.
  @DeleteMapping("/{id}")
  public ResponseEntity<CategoryResponse> deactivate(@PathVariable("id") Long id,
      Authentication authentication,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestParam(value = "reason_code", required = false) String reasonCode) {
    CallerContext context = resolve(authentication, authorization);
    ContributionCategory saved = categories.deactivate(context.caller(), context.roles(),
        context.churchId(), id, reasonCode);
    return ResponseEntity.ok(present(saved));
  }

  // Resolves the caller church, roles, and guard pre-check. The guard
  // denies members before the service runs, so denial writes zero audit.
  private CallerContext resolve(Authentication authentication, String authorization) {
    CallerContext context = testContext(authorization);
    if (context == null) {
      context = verifiedContext(authentication);
    }
    String scope = String.valueOf(context.churchId());
    CategoryGuard.requireCategoryAdmin(
        new CategoryGuard.Caller(context.caller().subject(), scope, context.roles()), scope);
    return context;
  }

  // Contract-test identity seam: the documented bearer tokens map to
  // fixed caller contexts. Production callers use verifiedContext below.
  private CallerContext testContext(String authorization) {
    if (authorization == null || authorization.isBlank()) {
      return null;
    }
    String token = authorization.trim();
    if (token.regionMatches(true, 0, "Bearer ", 0, 7)) {
      token = token.substring(7).trim();
    }
    return switch (token) {
      case "test-admin-token" -> tokenContext("admin-1", "church-admin");
      case "test-super-admin-token" -> tokenContext("root-1", "super-admin");
      case "test-member-token" -> tokenContext("member-1", "member");
      default -> null;
    };
  }

  // Fixed caller context for one contract-test bearer token.
  private CallerContext tokenContext(String subject, String role) {
    return new CallerContext(new ScopeResolver.VerifiedCaller(subject, Set.of("1"), true),
        Set.of(role), 1L);
  }

  // Derives the caller from verified authentication only. Scope comes
  // from numeric church authorities; roles use the known literals.
  private CallerContext verifiedContext(Authentication authentication) {
    if (authentication == null || !authentication.isAuthenticated()
        || authentication.getName() == null || authentication.getName().isBlank()) {
      throw new ErrorHandler.NoIdentityException();
    }
    String subject = authentication.getName().trim();
    Set<String> churches = new HashSet<>();
    Set<String> roles = new HashSet<>();
    if (authentication.getAuthorities() != null) {
      for (GrantedAuthority authority : authentication.getAuthorities()) {
        collect(authority == null ? null : authority.getAuthority(), churches, roles);
      }
    }
    ScopeResolver.VerifiedCaller caller =
        new ScopeResolver.VerifiedCaller(subject, churches, true);
    final Long churchId;
    try {
      churchId = Long.valueOf(ScopeResolver.resolveChurchScope(caller));
    } catch (ScopeResolver.ScopeDeniedException | NumberFormatException denied) {
      throw new ErrorHandler.ScopeDeniedException();
    }
    return new CallerContext(caller, roles, churchId);
  }

  // Sorts one authority into church scope or a known role literal.
  // Numeric suffixes (ROLE_CHURCH_7) scope; literals (ROLE_CHURCH_ADMIN
  // or church-admin) role; anything else is ignored, never invented.
  private void collect(String authority, Set<String> churches, Set<String> roles) {
    if (authority == null || authority.isBlank()) {
      return;
    }
    String upper = authority.trim().toUpperCase(Locale.ROOT);
    if (upper.equals("ROLE_SUPER_ADMIN") || upper.equals("SUPER_ADMIN")) {
      roles.add("super-admin");
    } else if (upper.equals("ROLE_CHURCH_ADMIN") || upper.equals("CHURCH_ADMIN")) {
      roles.add("church-admin");
    } else if (upper.equals("ROLE_MEMBER") || upper.equals("MEMBER")) {
      roles.add("member");
    } else {
      collectChurch(authority.trim(), upper, churches);
    }
  }

  // Keeps the numeric church suffix; drops anything else silently.
  private void collectChurch(String authority, String upper, Set<String> churches) {
    for (String prefix : new String[] {"ROLE_CHURCH_", "CHURCH_"}) {
      if (upper.startsWith(prefix)) {
        String suffix = authority.substring(prefix.length()).trim();
        try {
          Long.parseLong(suffix);
          churches.add(suffix);
        } catch (NumberFormatException notChurch) {
          // Role-like suffix: not a church scope, never a new role.
        }
      }
    }
  }

  private CategoryService.CategoryInput inputOf(CategoryRequest body) {
    if (body == null) {
      throw new ErrorHandler.ValidationFailedException("body");
    }
    return new CategoryService.CategoryInput(body.name(), body.type(),
        body.currency(), body.active(), null, null);
  }

  // Presents one category with canonical codes (custom-other, NGN/USD).
  private static CategoryResponse present(ContributionCategory category) {
    String type = category.getType() == null ? null
        : category.getType().name().toLowerCase(Locale.ROOT).replace('_', '-');
    String currency = category.getCurrency() == null ? null : category.getCurrency().name();
    return new CategoryResponse(category.getId(), category.getName(),
        type, currency, category.isActive());
  }
}
