package contrib.security;

import contrib.config.ErrorHandler;
import contrib.domain.ContributionCategory;
import java.util.Set;

// US2 category role guard (FR-004). Only church-admins of their own
// church and super-admins govern categories. Every other caller gets
// 403. No new roles exist: unknown roles deny closed. Deactivation
// stops submits through isSubmittable while past records stay intact.
public final class CategoryGuard {

  private CategoryGuard() {
  }

  // Server-side caller view: subject, owning church, verified roles.
  // Blank fields deny at requireCategoryAdmin; nothing throws here.
  public record Caller(String subject, String churchId, Set<String> roles) {
  }

  // Allows church-admins in their own church, super-admins anywhere.
  // Missing identity, blank scope, or any other role fails closed.
  public static void requireCategoryAdmin(Caller caller, String categoryChurch) {
    if (caller == null || isBlank(caller.subject())) {
      throw new ErrorHandler.ForbiddenException();
    }
    Set<String> roles = caller.roles() == null ? Set.of() : caller.roles();
    if (roles.contains("super-admin")) {
      return;
    }
    if (!roles.contains("church-admin")) {
      throw new ErrorHandler.ForbiddenException();
    }
    if (isBlank(caller.churchId()) || isBlank(categoryChurch)) {
      throw new ErrorHandler.ForbiddenException();
    }
    if (!caller.churchId().trim().equals(categoryChurch.trim())) {
      throw new ErrorHandler.ForbiddenException();
    }
  }

  // Reports true when members may still submit to this category.
  // Reads live entity state; a null category is never submittable.
  public static boolean canSubmit(ContributionCategory category) {
    return category != null && category.isSubmittable();
  }

  private static boolean isBlank(String value) {
    return value == null || value.trim().isEmpty();
  }
}
