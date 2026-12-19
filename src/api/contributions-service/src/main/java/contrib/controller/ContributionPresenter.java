package contrib.controller;

import contrib.domain.Contribution;
import java.util.LinkedHashMap;
import java.util.Map;

/** Canonical JSON shape for one contribution row. */
final class ContributionPresenter {

  private ContributionPresenter() {
  }

  /** Presents one contribution without a checkout URL (reads and history). */
  static Map<String, Object> present(Contribution contribution) {
    return present(contribution, null);
  }

  /** Presents one contribution with canonical snake_case codes plus checkoutUrl. */
  static Map<String, Object> present(Contribution contribution, String checkoutUrl) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("id", String.valueOf(contribution.getId()));
    row.put("church_id", String.valueOf(contribution.getChurchId()));
    row.put("category_id", String.valueOf(contribution.getCategoryId()));
    row.put("member_id", String.valueOf(contribution.getMemberId()));
    row.put("amountMinor", contribution.getAmountMinor());
    row.put("currency", contribution.getCurrency().name());
    row.put("status", contribution.getStatus().name().toLowerCase());
    row.put("gateway_reference", contribution.getGatewayReference());
    row.put("channel", contribution.getChannel().name());
    row.put("checkoutUrl", checkoutUrl);
    row.put("createdAt", contribution.getCreatedAt());
    return row;
  }
}
