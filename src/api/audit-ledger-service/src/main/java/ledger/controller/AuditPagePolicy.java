package ledger.controller;

import ledger.config.ErrorHandler;

/**
 * Page policy for audit reads. It bounds each page and fixes one stable sort.
 * FR-029 allows 100 records per page maximum in stable ledger order.
 */
public final class AuditPagePolicy {

  /** Maximum records per page. Larger sizes clamp to this value. */
  public static final int MAX_PAGE_SIZE = 100;

  /** Default page size when the caller omits size. */
  public static final int DEFAULT_PAGE_SIZE = 20;

  /** First page number. Pages start at one. */
  public static final int DEFAULT_PAGE = 1;

  /** Stable sort key. Ledger sequence ascends. Event identifier breaks ties. */
  public static final String SORT = "sequence,asc";

  /** Primary sort field. It matches the ledger sequence column. */
  public static final String SORT_FIELD = "sequence";

  /** Primary sort direction. It stays ascending for stable pages. */
  public static final String SORT_DIRECTION = "asc";

  /** Tie-break field. It keeps rows with equal sequence in fixed order. */
  public static final String TIE_BREAK_FIELD = "eventId";

  private AuditPagePolicy() {
  }

  /**
   * Clamps one page size to the allowed range.
   * @param size the requested size
   * @return the default when size is zero or negative, else at most 100
   */
  public static int clamp(int size) {
    if (size <= 0) {
      return DEFAULT_PAGE_SIZE;
    }
    return Math.min(size, MAX_PAGE_SIZE);
  }

  /**
   * Clamps one nullable page size to the allowed range.
   * @param size the requested size, null means default
   * @return the default when null or non-positive, else at most 100
   */
  public static int clamp(Integer size) {
    if (size == null) {
      return DEFAULT_PAGE_SIZE;
    }
    return clamp(size.intValue());
  }

  /**
   * Normalizes one page number to a valid page.
   * @param page the requested page
   * @return one when page is below one, else the requested page
   */
  public static int normalizePage(int page) {
    if (page < DEFAULT_PAGE) {
      return DEFAULT_PAGE;
    }
    return page;
  }

  /**
   * Normalizes one nullable page number to a valid page.
   * @param page the requested page, null means first page
   * @return one when null or below one, else the requested page
   */
  public static int normalizePage(Integer page) {
    if (page == null) {
      return DEFAULT_PAGE;
    }
    return normalizePage(page.intValue());
  }

  /**
   * Computes the zero-based offset for one page and size.
   * @param page the one-based page, values below one mean first page
   * @param size the requested size, clamped to 100 maximum
   * @return the offset, capped at the maximum integer value
   */
  public static int offset(int page, int size) {
    int safePage = normalizePage(page);
    int safeSize = clamp(size);
    long raw = (long) (safePage - 1) * safeSize;
    return (int) Math.min(raw, Integer.MAX_VALUE);
  }

  /**
   * Computes the zero-based offset for nullable page and size.
   * @param page the one-based page, null means first page
   * @param size the requested size, null means default size
   * @return the offset, capped at the maximum integer value
   */
  public static int offset(Integer page, Integer size) {
    return offset(normalizePage(page), clamp(size));
  }

  /**
   * Resolves one full page window in a single call. This is the single
   * enforced paging policy for audit reads: explicit page/size below one
   * fail with the validation envelope (HTTP 400), sizes above the maximum
   * clamp to 100, and omitted values take the defaults. The lenient clamp,
   * normalizePage, and offset helpers below stay pure offset math for
   * non-entry-point use and never silently fix request input here.
   * @param page the one-based page, null means first page
   * @param size the requested size, null means default size
   * @return the normalized page, clamped size, and offset
   */
  public static PageWindow resolve(Integer page, Integer size) {
    if (page != null && page < DEFAULT_PAGE) {
      throw new ErrorHandler.ValidationFailedException("page");
    }
    if (size != null && size < 1) {
      throw new ErrorHandler.ValidationFailedException("size");
    }
    int safePage = normalizePage(page);
    int safeSize = clamp(size);
    return new PageWindow(safePage, safeSize, offset(safePage, safeSize));
  }

  /** Normalized page window. Page is one-based. Offset is zero-based. */
  public record PageWindow(int page, int size, int offset) {
  }
}
