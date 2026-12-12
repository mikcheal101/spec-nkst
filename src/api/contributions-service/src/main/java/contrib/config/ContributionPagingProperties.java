package contrib.config;

import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

// Binds contributions.page-max-size (default 100 in application.yaml) and
// caps every list page before the query runs. Repository callers apply
// capped() so no request can page past the configured maximum.
@Component
@ConfigurationProperties(prefix = "contributions")
public class ContributionPagingProperties {

  private int pageMaxSize = 100;

  public int getPageMaxSize() {
    return pageMaxSize;
  }

  public void setPageMaxSize(int pageMaxSize) {
    if (pageMaxSize < 1) {
      throw new IllegalArgumentException("pageMaxSize stays positive");
    }
    this.pageMaxSize = pageMaxSize;
  }

  // Caps one requested page at page-max-size. Unpaged requests read
  // the first capped page. Page number and sort pass through.
  public Pageable capped(Pageable pageable) {
    Objects.requireNonNull(pageable, "pageable");
    if (!pageable.isPaged()) {
      return PageRequest.of(0, pageMaxSize);
    }
    return PageRequest.of(pageable.getPageNumber(),
        cappedSize(pageable.getPageSize()), pageable.getSort());
  }

  // Caps one raw size at page-max-size. Zero and negative sizes read one row.
  public int cappedSize(int requested) {
    return Math.min(Math.max(requested, 1), pageMaxSize);
  }
}
